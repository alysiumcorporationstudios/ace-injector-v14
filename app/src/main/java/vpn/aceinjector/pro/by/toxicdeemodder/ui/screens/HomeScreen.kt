package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.NetworkInspector
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.PayloadBuilder
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectionState
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceEmptyState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceFeatureIcon
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceHeroCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.LocalWalkthroughController
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.RewardedBoostCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.StatusDot
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.walkthroughTarget
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceBlue
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceHeroSub
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOrange
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceRed
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenTunnelMethod: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenAccount: () -> Unit
) {
    val context = LocalContext.current
    val ace = LocalAceColors.current
    var showServersSheet by remember { mutableStateOf(false) }
    var showUnlockPickerDialog by remember { mutableStateOf(false) }
    var pendingOfflineSaveServer by remember { mutableStateOf<ServerEntry?>(null) }
    var showPayloadDialog by remember { mutableStateOf(false) }
    var showProxyDialog by remember { mutableStateOf(false) }
    var showSniDialog by remember { mutableStateOf(false) }
    val pickerUnlocked = state.account.isPremium || state.serverPickerUnlocked

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startConnection()
        } else {
            viewModel.emitToast("VPN permission cancelled")
        }
    }

    val activeColor by animateColorAsState(
        targetValue = when (state.connectionState) {
            ConnectionState.CONNECTED -> ace.success
            ConnectionState.CONNECTING, ConnectionState.AUTHENTICATING, ConnectionState.PREPARING -> AceGold
            ConnectionState.STOPPING -> ace.danger
            ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.primary
        },
        label = "connect_color"
    )

    val unreadCount = remember(state.notifications) { state.notifications.count { !it.isRead } }
    val remoteRevisionHome by vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.revision.collectAsState()
    val gamingFlagOn = remember(remoteRevisionHome) {
        vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.gamingModeEnabled()
    }
    val gamingActive = gamingFlagOn && state.settings.gamingMode
    val scrollState = rememberScrollState()
    var viewportBounds by remember { mutableStateOf<Rect?>(null) }
    val walkthrough = LocalWalkthroughController.current

    LaunchedEffect(walkthrough?.isActive, walkthrough?.currentStep?.id) {
        val activeStep = walkthrough?.currentStep ?: return@LaunchedEffect
        if (!activeStep.scrollableHomeTarget) return@LaunchedEffect
        delay(60)
        val viewport = viewportBounds ?: return@LaunchedEffect
        val target = walkthrough.targetBounds(activeStep.id) ?: return@LaunchedEffect
        val pad = 48f
        val delta = when {
            target.top < viewport.top + pad -> target.top - (viewport.top + pad)
            target.bottom > viewport.bottom - pad -> target.bottom - (viewport.bottom - pad)
            else -> 0f
        }
        if (delta != 0f) {
            val dest = (scrollState.value + delta).toInt().coerceIn(0, scrollState.maxValue)
            scrollState.animateScrollTo(dest)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) viewportBounds = coords.boundsInRoot()
            }
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val remoteRevision = remoteRevisionHome
        val maintenance = androidx.compose.runtime.remember(remoteRevision) {
            vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.maintenance()
        }
        val demoOn = androidx.compose.runtime.remember(remoteRevision) {
            vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.isEnabled(
                vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.FLAG_REMOTE_CONFIG_DEMO,
                false
            )
        }
        androidx.compose.runtime.LaunchedEffect(demoOn) {
            vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.markFeatureSeen(
                vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.FLAG_REMOTE_CONFIG_DEMO,
                demoOn
            )
        }
        if (maintenance.isActive() &&
            (maintenance.blockConnect || state.maintenanceDismissedSignature != maintenance.signature())
        ) {
            vpn.aceinjector.pro.by.toxicdeemodder.ui.components.MaintenanceNotice(
                maintenance = maintenance,
                onDismiss = if (maintenance.blockConnect) null else {
                    { viewModel.dismissMaintenanceNotice(maintenance.signature()) }
                }
            )
        }
        if (demoOn) {
            AceCard {
                Text(
                    text = "Remote config demo",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "This card is controlled by the remote_config_demo feature flag.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        // Top Brand Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ACE Injector Pro",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${state.network.operator} • ${state.network.localIp}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = {
                    viewModel.refreshNetwork()
                    viewModel.emitToast("Network refreshed (${state.network.networkType})")
                },
                modifier = Modifier.testTag("refresh_network_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh network")
            }
            IconButton(
                onClick = onOpenNotifications,
                modifier = Modifier.testTag("open_notifications_button")
            ) {
                Box {
                    Icon(Icons.Filled.Notifications, contentDescription = "Notifications")
                    if (unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(AceRed)
                        )
                    }
                }
            }
            IconButton(
                onClick = onOpenAccount,
                modifier = Modifier.testTag("open_account_button")
            ) {
                Icon(Icons.Filled.Shield, contentDescription = "Account and plan", tint = if (state.account.isPremium) AceGold else MaterialTheme.colorScheme.onSurface)
            }
        }

        val connectBlockedMessage = run {
            val maintenanceNow = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.maintenance()
            if (maintenanceNow.isActive() && maintenanceNow.blockConnect && !state.connectionState.isActive) {
                maintenanceNow.message.ifBlank { "ACE Injector is under maintenance. Please try again later." }
            } else null
        }
        fun toggleConnect() {
            if (state.connectionState.isActive) {
                viewModel.stopConnection()
                viewModel.maybeShowInterstitial(context as? Activity)
            } else if (gamingActive) {
                viewModel.requestGamingConnect(context as? Activity)
            } else {
                val prepIntent = VpnService.prepare(context)
                if (prepIntent != null) {
                    vpnPrepareLauncher.launch(prepIntent)
                } else {
                    viewModel.startConnection()
                }
            }
        }
        vpn.aceinjector.pro.by.toxicdeemodder.ui.components.HomeModeCardStack(
            gamingEnabled = gamingFlagOn,
            gamingSelected = gamingActive,
            onSelectGaming = { viewModel.setGamingMode(true) },
            onSelectVpn = { viewModel.setGamingMode(false) },
            vpnCard = {
        AceHeroCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusDot(
                    color = when (state.connectionState) {
                        ConnectionState.CONNECTED -> AceGreen
                        ConnectionState.DISCONNECTED -> AceHeroSub
                        else -> AceGold
                    },
                    label = state.connectionState.label.uppercase()
                )
                Text(
                    text = if (state.connectionState == ConnectionState.CONNECTED) {
                        NetworkInspector.formatDuration(state.traffic.sessionDurationMs)
                    } else {
                        state.network.networkType
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = state.settings.activeServerName.ifBlank { state.settings.tunnelMethod.title },
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = state.settings.tunnelMethod.description,
                style = MaterialTheme.typography.bodySmall,
                color = AceHeroSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(16.dp))

            // Live Traffic Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Download, contentDescription = "Download", tint = AceBlue, modifier = Modifier.size(16.dp))
                    Column {
                        Text(NetworkInspector.formatBytes(state.traffic.downBytes), style = MaterialTheme.typography.labelLarge, color = Color.White)
                        Text("${NetworkInspector.formatBytes(state.traffic.downSpeedBps)}/s", style = MaterialTheme.typography.labelSmall, color = AceHeroSub)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Upload, contentDescription = "Upload", tint = AceGreen, modifier = Modifier.size(16.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(NetworkInspector.formatBytes(state.traffic.upBytes), style = MaterialTheme.typography.labelLarge, color = Color.White)
                        Text("${NetworkInspector.formatBytes(state.traffic.upSpeedBps)}/s", style = MaterialTheme.typography.labelSmall, color = AceHeroSub)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            val maintenanceNow = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.maintenance()
            val connectBlocked = maintenanceNow.isActive() && maintenanceNow.blockConnect && !state.connectionState.isActive
            if (connectBlocked) {
                Text(
                    text = maintenanceNow.message.ifBlank { "ACE Injector is under maintenance. Please try again later." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("connect_maintenance_message")
                )
            } else {
            Button(
                onClick = {
                    if (state.connectionState.isActive) {
                        viewModel.stopConnection()
                        viewModel.maybeShowInterstitial(context as? Activity)
                    } else {
                        val prepIntent = VpnService.prepare(context)
                        if (prepIntent != null) {
                            vpnPrepareLauncher.launch(prepIntent)
                        } else {
                            viewModel.startConnection()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.connectionState.isActive) AceRed else AceGold,
                    contentColor = if (state.connectionState.isActive) Color.White else AceOnGold
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .walkthroughTarget("home_connect_button")
                    .testTag("connect_button")
            ) {
                Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.connectionState.isActive) "DISCONNECT" else "CONNECT",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            }
        }
            },
            gamingCard = {
                vpn.aceinjector.pro.by.toxicdeemodder.ui.components.GamingHeroCard(
                    connectionState = state.connectionState,
                    serverName = state.settings.activeServerName,
                    stats = state.gamingStats,
                    downSpeedBps = state.traffic.downSpeedBps,
                    upSpeedBps = state.traffic.upSpeedBps,
                    connectBlockedMessage = connectBlockedMessage,
                    onConnectToggle = { toggleConnect() }
                )
            }
        )

        // Free-time & optional rewarded video boost
        if (!state.account.isPremium && !gamingActive) {
            Box(modifier = Modifier.fillMaxWidth().walkthroughTarget("home_boost_card")) {
                RewardedBoostCard(
                    adState = state.adState,
                    remainingFreeMs = state.settings.remainingFreeMs,
                    cooldownRemainingSec = state.rewardedCooldownRemainingSec,
                    isPremium = state.account.isPremium,
                    onWatchAd = {
                        val act = context as? Activity
                        if (act != null) viewModel.showRewardedAd(act)
                        else viewModel.emitToast("Unable to launch video ad right now")
                    },
                    onUpgrade = onOpenPremium
                )
            }
            AceInlineBannerCard(
                isPremium = state.account.isPremium,
                adsInitialized = state.adState.initialized
            )
        }
        if (gamingActive && !state.account.isPremium) {
            AceCard(onClick = onOpenPremium) {
                Text("Go Pro — remove ads", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Gaming Mode stays free. Premium removes ads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AceInlineBannerCard(
                isPremium = state.account.isPremium,
                adsInitialized = state.adState.initialized
            )
        }

        // Server Picker Card (one-time rewarded ad unlock for free users)
        AceCard(
            modifier = Modifier
                .walkthroughTarget("home_server_picker")
                .testTag("server_picker_card"),
            onClick = {
                if (pickerUnlocked) {
                    showServersSheet = true
                    viewModel.refreshServers()
                } else {
                    showUnlockPickerDialog = true
                }
            }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AceFeatureIcon(
                    icon = if (pickerUnlocked) Icons.Filled.Public else Icons.Filled.Lock,
                    tint = if (pickerUnlocked) MaterialTheme.colorScheme.primary else AceGold
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = state.settings.activeServerName.ifBlank { "Pick a server / tweak" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!pickerUnlocked) {
                            AceChip("LOCKED", AceOnGold, AceGold)
                        }
                    }
                    Text(
                        text = when {
                            !pickerUnlocked -> "Watch a short ad once to unlock server picker"
                            state.servers.isNotEmpty() -> "${state.servers.size} servers • ${state.savedOfflineTweaks.size} saved offline"
                            else -> "Tap to load online or offline tweaks"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (gamingActive) {
            AceCard(
                onClick = { viewModel.findBestGamingServer() },
                modifier = Modifier.testTag("find_best_gaming_server")
            ) {
                Text(
                    if (state.gamingFindingBest) "Finding best server…" else "Find best server",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Pings SSH Direct servers and selects the lowest latency.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Tunnel Method & Quick Actions Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!gamingActive) {
            AceCard(
                modifier = Modifier
                    .weight(1f)
                    .walkthroughTarget("home_tunnel_method")
                    .testTag("tunnel_method_card"),
                onClick = onOpenTunnelMethod
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Method", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            state.settings.tunnelMethod.shortLabel,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            }
            AceCard(
                modifier = Modifier
                    .weight(0.5f)
                    .walkthroughTarget("home_logs")
                    .testTag("open_logs_card"),
                onClick = onOpenLogs
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Description, contentDescription = "Logs", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(2.dp))
                    Text("Logs", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (!gamingActive) {
            AceCard(
                modifier = Modifier
                    .weight(0.5f)
                    .walkthroughTarget("home_aspire")
                    .testTag("open_aspire_card"),
                onClick = onOpenAi
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "ASPIRE AI", tint = AceGold, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(2.dp))
                    Text("ASPIRE", style = MaterialTheme.typography.labelSmall)
                }
            }
            }
        }

        // Config Card: strictly scoped to the selected TunnelMethod
        if (!gamingActive) {
        val method = state.settings.tunnelMethod
        val locked = state.settings.configLocked
        val activeV2 = if (method.isV2Ray) {
            state.v2rayProfiles.find { it.id == state.settings.activeV2RayId }
        } else null
        AceCard(modifier = Modifier.walkthroughTarget("home_tunnel_config")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Tunnel Configuration", style = MaterialTheme.typography.titleMedium)
                if (method.supportsPayload && !locked) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Custom", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = state.settings.customPayload,
                            onCheckedChange = { viewModel.setCustomPayload(it) }
                        )
                    }
                } else {
                    AceChip(label = method.shortLabel.uppercase(), color = MaterialTheme.colorScheme.primary)
                }
            }

            if (locked || activeV2?.locked == true) {
                AceChip(label = "LOCKED CONFIG", color = AceGold, modifier = Modifier.padding(top = 6.dp))
            }

            if (state.settings.configMessage.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ConfigNoteText(
                    note = state.settings.configMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fadeColor = MaterialTheme.colorScheme.surface
                )
            }

            if (method.supportsPayload) {
                if (locked) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Payload: •••••• (locked)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (state.settings.customPayload) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.settings.payload,
                        onValueChange = { viewModel.updatePayload(it) },
                        label = { Text("HTTP Payload") },
                        placeholder = { Text("GET / HTTP/1.1[crlf]Host: ...") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showPayloadDialog = true },
                        modifier = Modifier.fillMaxWidth().testTag("open_payload_generator"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Payload Generator")
                    }
                }
            }

            if (method.supportsProxy) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = !locked) { showProxyDialog = true }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Dns, contentDescription = null, tint = activeColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Remote Proxy", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = when {
                                locked -> "•••••• (locked)"
                                state.settings.proxyHost.isBlank() -> "none"
                                else -> "${state.settings.proxyHost}:${state.settings.proxyPort}"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (!locked) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (method.supportsSni) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(enabled = !locked) { showSniDialog = true }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, tint = activeColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Server Spoof (SNI)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = when {
                                locked -> "•••••• (locked)"
                                state.settings.sniHost.isBlank() -> "none"
                                else -> state.settings.sniHost
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (!locked) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (!method.supportsPayload && !method.supportsProxy && !method.supportsSni) {
                Spacer(Modifier.height(8.dp))
                val summary = when (method) {
                    vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod.SLOWDNS ->
                        if (locked) "SlowDNS: •••••• (locked)" else "SlowDNS NS: ${state.settings.slowDnsNs.ifBlank { "not set" }}"
                    vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod.HYSTERIA2 ->
                        if (locked) "Hysteria 2: •••••• (locked)" else "Endpoint: ${state.settings.hy2Endpoint.ifBlank { "not set" }}"
                    vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod.SSH_UDPGW ->
                        if (locked) "UDPGW: •••••• (locked)" else "Gateway: ${state.settings.udpgwAddr.ifBlank { "127.0.0.1:7300" }}"
                    vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod.V2RAY ->
                        activeV2?.displaySummary() ?: "Tap Method to select or import a V2Ray profile"
                    else -> method.description
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        }
    }

    if (showUnlockPickerDialog) {
        val cooldown = state.rewardedCooldownRemainingSec
        AlertDialog(
            onDismissRequest = { showUnlockPickerDialog = false },
            icon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = AceGold) },
            title = { Text("Unlock Server Picker") },
            text = {
                Text(
                    if (cooldown > 0) {
                        "Watch one short ad to permanently unlock the server picker and tweak library. Please wait ${cooldown}s before watching another ad, or upgrade to ACE Premium for instant access."
                    } else {
                        "Watch one short ad to permanently unlock the server picker and tweak library. You will only need to do this once."
                    }
                )
            },
            confirmButton = {
                Button(
                    enabled = cooldown <= 0,
                    onClick = {
                        val act = context as? Activity
                        if (act != null) {
                            showUnlockPickerDialog = false
                            viewModel.unlockServerPickerWithAd(act) {
                                showServersSheet = true
                                viewModel.refreshServers()
                            }
                        } else {
                            viewModel.emitToast("Unable to open ad right now")
                        }
                    },
                    modifier = Modifier.testTag("unlock_picker_watch_ad_button")
                ) {
                    Text(if (cooldown > 0) "Wait ${cooldown}s" else "Watch Short Ad")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showUnlockPickerDialog = false
                            onOpenPremium()
                        }
                    ) { Text("Go Pro") }
                    TextButton(onClick = { showUnlockPickerDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    pendingOfflineSaveServer?.let { serverToSave ->
        val cooldown = state.rewardedCooldownRemainingSec
        AlertDialog(
            onDismissRequest = { pendingOfflineSaveServer = null },
            icon = { Icon(Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Save Tweak Offline") },
            text = {
                Text(
                    if (cooldown > 0) {
                        "Watch a short ad to download \"${serverToSave.name}\" for offline use. Please wait ${cooldown}s before watching another ad."
                    } else {
                        "Watch a short ad to save \"${serverToSave.name}\" on your device so you can select and use it anytime without internet."
                    }
                )
            },
            confirmButton = {
                Button(
                    enabled = cooldown <= 0,
                    onClick = {
                        val act = context as? Activity
                        val target = serverToSave
                        pendingOfflineSaveServer = null
                        if (act != null) {
                            viewModel.saveTweakOfflineWithAd(act, target)
                        } else {
                            viewModel.emitToast("Unable to open ad right now")
                        }
                    },
                    modifier = Modifier.testTag("save_tweak_watch_ad_button")
                ) {
                    Text(if (cooldown > 0) "Wait ${cooldown}s" else "Watch Short Ad")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            pendingOfflineSaveServer = null
                            onOpenPremium()
                        }
                    ) { Text("Go Pro") }
                    TextButton(onClick = { pendingOfflineSaveServer = null }) { Text("Cancel") }
                }
            }
        )
    }

    if (showServersSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showServersSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background
        ) {
            ServerPickerSheetContent(
                state = if (gamingActive) {
                    state.copy(
                        servers = state.servers.filter {
                            vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.isPlainSshDirect(it)
                        },
                        savedOfflineTweaks = state.savedOfflineTweaks.filter {
                            vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingMode.isPlainSshDirect(it)
                        }
                    )
                } else state,
                onSelect = { server ->
                    if (viewModel.applyServer(server, context as? android.app.Activity)) showServersSheet = false
                },
                onToggleFav = { viewModel.toggleFavourite(it) },
                onSaveOffline = { server, alreadySaved ->
                    if (alreadySaved) {
                        viewModel.removeOfflineTweak(server.id)
                    } else if (state.account.isPremium) {
                        val act = context as? Activity
                        if (act != null) viewModel.saveTweakOfflineWithAd(act, server)
                    } else {
                        pendingOfflineSaveServer = server
                    }
                },
                onRefresh = { viewModel.refreshServers() },
                onClose = { showServersSheet = false }
            )
        }
    }

    if (showPayloadDialog) {
        PayloadGeneratorDialog(
            onDismiss = { showPayloadDialog = false },
            onGenerated = { payload ->
                viewModel.updatePayload(payload)
                viewModel.setCustomPayload(true)
                showPayloadDialog = false
                viewModel.emitToast("Payload generated")
            }
        )
    }

    if (showProxyDialog) {
        var host by remember { mutableStateOf(state.settings.proxyHost) }
        var port by remember { mutableStateOf(state.settings.proxyPort.toString()) }
        AlertDialog(
            onDismissRequest = { showProxyDialog = false },
            title = { Text("Remote Proxy") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Proxy IP / Host") }, singleLine = true)
                    OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateProxy(host, port.toIntOrNull() ?: 8080)
                    showProxyDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showProxyDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSniDialog) {
        var sni by remember { mutableStateOf(state.settings.sniHost) }
        AlertDialog(
            onDismissRequest = { showSniDialog = false },
            title = { Text("Server Spoof (SNI)") },
            text = {
                OutlinedTextField(
                    value = sni,
                    onValueChange = { sni = it },
                    label = { Text("SNI hostname (e.g. m.facebook.com)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateSni(sni)
                    showSniDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSniDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ServerPickerSheetContent(
    state: AceUiState,
    onSelect: (ServerEntry) -> Unit,
    onToggleFav: (String) -> Unit,
    onSaveOffline: (ServerEntry, Boolean) -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit
) {
    val favs = state.settings.favourites
    val savedIds = remember(state.savedOfflineTweaks) { state.savedOfflineTweaks.map { it.id }.toSet() }
    var showSavedOnly by remember { mutableStateOf(false) }
    val sorted = remember(state.servers, state.savedOfflineTweaks, favs, showSavedOnly) {
        val base = if (showSavedOnly) state.savedOfflineTweaks else state.servers
        base.sortedWith(
            compareByDescending<ServerEntry> { it.id in favs }
                .thenByDescending { it.id in savedIds }
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Pick a server / tweak", style = MaterialTheme.typography.titleLarge)
                if (state.serversOffline) {
                    Text("Offline — showing downloaded tweaks", style = MaterialTheme.typography.labelSmall, color = AceOrange)
                }
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh servers") }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !showSavedOnly,
                onClick = { showSavedOnly = false },
                label = { Text("All (${state.servers.size})") },
                modifier = Modifier.testTag("servers_filter_all")
            )
            FilterChip(
                selected = showSavedOnly,
                onClick = { showSavedOnly = true },
                label = { Text("Saved offline (${savedIds.size})") },
                modifier = Modifier.testTag("servers_filter_saved")
            )
        }

        if (state.serversLoading) {
            Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (sorted.isEmpty()) {
            AceEmptyState(
                icon = Icons.Filled.Public,
                title = if (showSavedOnly) "No offline tweaks saved" else "No servers loaded",
                body = if (showSavedOnly) {
                    "Tap the download button on any server tweak to save it for offline use."
                } else {
                    state.serversError ?: "Connect to the internet to load and save server tweaks."
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sorted, key = { it.id }) { server ->
                    val isSelected = server.name == state.settings.activeServerName
                    val isFav = server.id in favs
                    val isSavedOffline = server.id in savedIds
                    AceCard(onClick = { onSelect(server) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = (if (isSelected) "✓ " else "") + server.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (server.isPremium) AceChip("PREMIUM", AceOnGold, AceGold)
                                    if (server.isV2Ray) AceChip("V2RAY", AceBlue)
                                    if (isSavedOffline) AceChip("OFFLINE", Color.White, AceGreen)
                                    val statusColor = when (server.status.lowercase()) {
                                        "busy" -> AceOrange
                                        "maintenance" -> AceRed
                                        else -> AceGreen
                                    }
                                    val latency = server.latencyMs?.let { " • ${it}ms" }.orEmpty()
                                    StatusDot(statusColor, "${server.status.uppercase()}$latency")
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = server.subtitle(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (server.statusNote.isNotBlank()) {
                                    vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ConfigNoteText(
                                        note = server.statusNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fadeColor = MaterialTheme.colorScheme.surface
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onSaveOffline(server, isSavedOffline) },
                                modifier = Modifier.testTag("save_offline_tweak_button")
                            ) {
                                Icon(
                                    imageVector = if (isSavedOffline) Icons.Filled.DownloadDone else Icons.Filled.Download,
                                    contentDescription = if (isSavedOffline) "Saved offline (tap to remove)" else "Download for offline use",
                                    tint = if (isSavedOffline) AceGreen else MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { onToggleFav(server.id) }) {
                                Icon(
                                    imageVector = if (isFav) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = if (isFav) "Remove favourite" else "Add favourite",
                                    tint = AceGold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayloadGeneratorDialog(
    onDismiss: () -> Unit,
    onGenerated: (String) -> Unit
) {
    var host by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf(PayloadBuilder.presets.first()) }
    var presetMenuExpanded by remember { mutableStateOf(false) }
    var requestMethod by remember { mutableStateOf("GET") }
    var injectMethod by remember { mutableStateOf("Normal") }
    var queryMode by remember { mutableStateOf("None") }
    var splitMode by remember { mutableStateOf("None") }
    var onlineHost by remember { mutableStateOf(true) }
    var forwardHost by remember { mutableStateOf(false) }
    var reverseProxy by remember { mutableStateOf(false) }
    var keepAlive by remember { mutableStateOf(true) }
    var fullHost by remember { mutableStateOf(false) }
    var dualConnect by remember { mutableStateOf(false) }
    var userAgent by remember { mutableStateOf(true) }
    var randomCase by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Payload Generator") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExposedDropdownMenuBox(expanded = presetMenuExpanded, onExpandedChange = { presetMenuExpanded = it }) {
                    OutlinedTextField(
                        value = selectedPreset.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Carrier Preset") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = presetMenuExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = presetMenuExpanded, onDismissRequest = { presetMenuExpanded = false }) {
                        PayloadBuilder.presets.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text(preset.name) },
                                onClick = {
                                    selectedPreset = preset
                                    presetMenuExpanded = false
                                    if (preset.hosts.isNotEmpty() && host.isBlank()) host = preset.hosts.first()
                                    requestMethod = preset.method
                                    injectMethod = preset.inject
                                    keepAlive = preset.keepAlive
                                    dualConnect = preset.dualConnect
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("URL / Bug Host") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Inject Method", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PayloadBuilder.injectMethods.forEach { m ->
                        FilterChip(selected = injectMethod == m, onClick = { injectMethod = m }, label = { Text(m.substringBefore(" ")) })
                    }
                }
                Text("Request Method", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("GET", "POST", "CONNECT", "HEAD").forEach { m ->
                        FilterChip(selected = requestMethod == m, onClick = { requestMethod = m }, label = { Text(m) })
                    }
                }
                Text("Query Mode", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PayloadBuilder.queryModes.forEach { m ->
                        FilterChip(selected = queryMode == m, onClick = { queryMode = m }, label = { Text(m.substringBefore(" ")) })
                    }
                }
                Text("Split Mode", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PayloadBuilder.splitModes.forEach { m ->
                        FilterChip(selected = splitMode == m, onClick = { splitMode = m }, label = { Text(m.substringBefore(" ")) })
                    }
                }
                FlagRow("Online Host", onlineHost) { onlineHost = it }
                FlagRow("Forward Host", forwardHost) { forwardHost = it }
                FlagRow("Reverse Proxy", reverseProxy) { reverseProxy = it }
                FlagRow("Keep-Alive", keepAlive) { keepAlive = it }
                FlagRow("Full Host", fullHost) { fullHost = it }
                FlagRow("Dual Connect", dualConnect) { dualConnect = it }
                FlagRow("User-Agent", userAgent) { userAgent = it }
                FlagRow("Random Case", randomCase) { randomCase = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = PayloadBuilder.build(
                        PayloadBuilder.Options(
                            host = host,
                            requestMethod = requestMethod,
                            injectMethod = injectMethod,
                            queryMode = queryMode,
                            splitMode = splitMode,
                            onlineHost = onlineHost,
                            forwardHost = forwardHost,
                            reverseProxy = reverseProxy,
                            keepAlive = keepAlive,
                            fullHost = fullHost,
                            dualConnect = dualConnect,
                            userAgent = userAgent,
                            randomCase = randomCase
                        )
                    )
                    onGenerated(result)
                },
                modifier = Modifier.testTag("generate_payload_confirm")
            ) { Text("Generate") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun FlagRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
