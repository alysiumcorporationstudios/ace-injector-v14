package vpn.aceinjector.pro.by.toxicdeemodder

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AcePreferences
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AdPrivacyConsentDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AdsUnavailableFallbackDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AnnouncementDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ConfigMessageDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.DeviceRemovedDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ImportPasswordDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.LocalWalkthroughController
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.NewDeviceAlertDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.SshCredentialsRequiredDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.StatsNoticeDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.WalkthroughOverlay
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.buildAceWalkthroughSteps
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.rememberWalkthroughController
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.walkthroughTarget
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.AboutSecurityScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.AccountScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.AppLockScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.AspireAiScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.CommunityScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.DataAlertsScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.DataUsageScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.DnsPresetsScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.HomeScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.HostCheckerScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.LogsScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.NotificationsScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.OnboardingScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.PremiumScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.ScheduleScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.AceSplashScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.SettingsScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.SplitTunnelScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.ToolsHubScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.TunnelMethodScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.V2RayEditorScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.screens.V2RayProfilesScreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceInjectorTheme

private object Routes {
    const val HOME = "home"
    const val PROFILES = "profiles"
    const val TOOLS = "tools"
    const val COMMUNITY = "community"
    const val SETTINGS = "settings"

    const val TUNNEL_METHOD = "tunnel_method"
    const val V2RAY_EDITOR = "v2ray_editor?profileId={profileId}"
    const val HOST_CHECKER = "host_checker"
    const val LOGS = "logs"
    const val ASPIRE_AI = "aspire_ai?prompt={prompt}"
    const val DATA_USAGE = "data_usage"
    const val NOTIFICATIONS = "notifications"
    const val ACCOUNT = "account"
    const val PREMIUM = "premium"
    const val SPLIT_TUNNEL = "split_tunnel"
    const val DNS_PRESETS = "dns_presets"
    const val SCHEDULE = "schedule"
    const val DATA_ALERTS = "data_alerts"
    const val APP_LOCK = "app_lock"
    const val ABOUT = "about"
}

private data class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

private val topTabs = listOf(
    TopTab(Routes.HOME, "Home", Icons.Filled.Home, "nav_home"),
    TopTab(Routes.PROFILES, "Profiles", Icons.Filled.Public, "nav_profiles"),
    TopTab(Routes.TOOLS, "Tools", Icons.Filled.Build, "nav_tools"),
    TopTab(Routes.COMMUNITY, "Community", Icons.Filled.Forum, "nav_community"),
    TopTab(Routes.SETTINGS, "Settings", Icons.Filled.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {
    private val viewModel: AceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = AcePreferences(this)
        val launchOpenCount = if (savedInstanceState == null) {
            prefs.incrementAppOpenCount()
        } else {
            // Avoid double-incrementing on configuration changes while still knowing current cycle.
            getSharedPreferences(AcePreferences.PREFS_NAME, MODE_PRIVATE).getInt("app_open_count", 1)
        }
        com.nusantara.injector.account.PremiumPaywall.setHandler { _, feature, _ ->
            viewModel.emitToast("$feature requires ACE Premium")
            viewModel.requestOpenRoute(Routes.PREMIUM)
        }
        handleOAuthIntent(intent)
        if (intent?.getBooleanExtra(
                vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.EXTRA_INSTALL_UPDATE,
                false
            ) == true
        ) {
            vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.installReadyApk(this)
        }

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                        Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val vpnPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                viewModel.onVpnPermissionResult(result.resultCode == RESULT_OK)
            }
            LaunchedEffect(Unit) {
                viewModel.vpnPermissionRequest.collect { permIntent ->
                    vpnPermLauncher.launch(permIntent)
                }
            }
            LaunchedEffect(lifecycleOwner) {
                viewModel.interstitialRequest.collect {
                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        viewModel.maybeShowInterstitial(this@MainActivity)
                    }
                }
            }

            LaunchedEffect(state.settings.hideRecents) {
                if (state.settings.hideRecents) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            AceInjectorTheme(
                nightMode = state.settings.nightMode,
                amoled = state.settings.amoled,
                accentOption = state.settings.accent,
                fontOption = state.settings.font
            ) {
                val snackbarHostState = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    viewModel.toast.collect { msg ->
                        snackbarHostState.showSnackbar(msg)
                    }
                }

                var showSplash by rememberSaveable { mutableStateOf(true) }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (!state.settings.onboarded) {
                        Scaffold(
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets.safeDrawing
                        ) { _ ->
                        OnboardingScreen(
                            onGoogleSignIn = {
                                val url = viewModel.googleAuthUrl()
                                if (url == null) {
                                    viewModel.emitToast("Set SUPABASE_URL & SUPABASE_KEY in Secrets first")
                                } else {
                                    val ok = runCatching {
                                        CustomTabsIntent.Builder().build().launchUrl(this@MainActivity, Uri.parse(url))
                                    }.isSuccess
                                    if (!ok) {
                                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    }
                                }
                            },
                            onContinueGuest = { viewModel.completeOnboarding(asGuest = true) }
                        )
                    }
                } else {
                    var welcomePending by rememberSaveable { mutableStateOf(!prefs.hasSeenWelcomePopup()) }
                    var telegramPending by rememberSaveable { mutableStateOf(prefs.hasSeenWalkthrough()) }
                    var ratePending by rememberSaveable { mutableStateOf(launchOpenCount >= 2 && launchOpenCount % 2 == 0) }
                    val showAdConsent = state.showAdConsentDialog && !state.account.isPremium

                    val versionInfo = state.versionInfo
                    val mustUpdate = versionInfo?.updateBlocked == true
                    val showOptionalUpdate = versionInfo?.updateAvailable == true && !mustUpdate && !state.updateDismissedOptional

                    val showAdsUnavailable = state.adState.showAdsUnavailableDialog && !state.account.isPremium
                    val blockingDialogVisible = mustUpdate ||
                        showOptionalUpdate ||
                        state.showInstallPrompt ||
                        state.showWelcomeGiftDialog ||
                        state.showWhatsNewDialog ||
                        showAdConsent ||
                        showAdsUnavailable ||
                        state.showPremiumExpiredDialog ||
                        state.showDeviceRemovedDialog ||
                        state.pendingNewDeviceAlert != null ||
                        state.activeAnnouncement != null ||
                        state.showSshRequiredDialog ||
                        state.pendingImportRaw != null ||
                        state.pendingConfigMessage != null ||
                        welcomePending ||
                        state.showStatsNoticeDialog

                    val walkthroughEnabled = vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig
                        .isEnabled(
                            vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.FLAG_WALKTHROUGH_TOUR,
                            true
                        )
                    val canAutoStartWalkthrough = !showSplash &&
                        !blockingDialogVisible &&
                        !state.settings.walkthroughSeen &&
                        walkthroughEnabled

                    AceAppShell(
                        state = state,
                        viewModel = viewModel,
                        snackbarHostState = snackbarHostState,
                        canAutoStartWalkthrough = canAutoStartWalkthrough
                    )

                    if (!showSplash) {
                        if (mustUpdate && versionInfo != null) {
                            UpdateRequiredDialog(
                                info = versionInfo,
                                checking = state.versionChecking,
                                downloading = state.updateDownloading,
                                progressPercent = state.updateProgressPercent,
                                downloadedBytes = state.updateDownloadedBytes,
                                totalBytes = state.updateTotalBytes,
                                ready = state.updateReady,
                                onUpdate = {
                                    viewModel.installOrStartUpdate()
                                    val ready = vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater
                                        .isUpdateReady(this@MainActivity)
                                    if (!ready && versionInfo.resolvedApkUrl.isBlank()) {
                                        openExternalUrl(versionInfo.downloadUrl)
                                    }
                                },
                                onRetry = { viewModel.checkForAppUpdate(manual = true) },
                                onDismiss = null
                            )
                        } else if (state.showInstallPrompt) {
                            UpdateReadyDialog(
                                versionName = vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater
                                    .readyVersionName(this@MainActivity)
                                    .ifBlank { versionInfo?.latestVersion.orEmpty() },
                                onInstall = {
                                    viewModel.installOrStartUpdate()
                                    viewModel.dismissInstallPrompt()
                                },
                                onDismiss = { viewModel.dismissInstallPrompt() }
                            )
                        } else if (showOptionalUpdate && versionInfo != null) {
                            UpdateRequiredDialog(
                                info = versionInfo,
                                checking = state.versionChecking,
                                downloading = state.updateDownloading,
                                progressPercent = state.updateProgressPercent,
                                downloadedBytes = state.updateDownloadedBytes,
                                totalBytes = state.updateTotalBytes,
                                ready = state.updateReady,
                                onUpdate = {
                                    viewModel.installOrStartUpdate()
                                    val ready = vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater
                                        .isUpdateReady(this@MainActivity)
                                    if (!ready && versionInfo.resolvedApkUrl.isBlank()) {
                                        openExternalUrl(versionInfo.downloadUrl)
                                    }
                                },
                                onRetry = { viewModel.checkForAppUpdate(manual = true) },
                                onDismiss = { viewModel.dismissOptionalUpdate() }
                            )
                        } else if (showAdConsent) {
                            AdPrivacyConsentDialog(
                                onAcceptPersonalized = { viewModel.saveAdConsent(granted = true) },
                                onUseContextual = { viewModel.saveAdConsent(granted = false) }
                            )
                        } else if (showAdsUnavailable) {
                            AdsUnavailableFallbackDialog(
                                canClaim = vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager.canClaimFallbackTime(this@MainActivity),
                                claimsRemainingToday = vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager.fallbackClaimsRemainingToday(this@MainActivity),
                                cooldownRemainingMs = vpn.aceinjector.pro.by.toxicdeemodder.ads.UnityAdsManager.fallbackCooldownRemainingMs(this@MainActivity),
                                onClaimFreeTime = { viewModel.claimFallbackFreeTime() },
                                onDismiss = { viewModel.dismissAdsUnavailableDialog() }
                            )
                        } else if (state.showPremiumExpiredDialog) {
                            PremiumExpiredDialog(
                                onRenew = {
                                    viewModel.dismissPremiumExpiredNotice()
                                    val checkoutUrl = BuildConfig.POLAR_CHECKOUT_URL.trim()
                                    if (checkoutUrl.startsWith("https://")) {
                                        openExternalUrl(checkoutUrl)
                                    } else {
                                        viewModel.requestOpenRoute(Routes.PREMIUM)
                                    }
                                },
                                onDismiss = { viewModel.dismissPremiumExpiredNotice() }
                            )
                        } else if (state.showSshRequiredDialog) {
                            SshCredentialsRequiredDialog(
                                methodTitle = state.settings.tunnelMethod.title,
                                onOpenSettings = {
                                    viewModel.dismissSshRequiredDialog()
                                    viewModel.requestOpenRoute(Routes.SETTINGS)
                                    viewModel.emitToast("Tap SSH Credentials to configure")
                                },
                                onDismiss = { viewModel.dismissSshRequiredDialog() }
                            )
                        } else if (state.pendingImportRaw != null) {
                            ImportPasswordDialog(
                                errorText = state.pendingImportError,
                                onDismiss = { viewModel.dismissImportPasswordDialog() },
                                onSubmit = { pwd -> viewModel.submitImportPassword(pwd) }
                            )
                        } else if (state.showDeviceRemovedDialog) {
                            DeviceRemovedDialog(
                                onDismiss = { viewModel.dismissDeviceRemovedDialog() }
                            )
                        } else if (state.pendingNewDeviceAlert != null) {
                            val dev = state.pendingNewDeviceAlert!!
                            NewDeviceAlertDialog(
                                device = dev,
                                isTunnelActive = state.connectionState.isActive,
                                onRemoveAndDisconnect = { viewModel.removeNewDeviceAndDisconnect(dev) },
                                onKeepDevice = { viewModel.keepNewDeviceAlert(dev) }
                            )
                        } else if (state.pendingConfigMessage != null) {
                            val (msgTitle, msgBody) = state.pendingConfigMessage!!
                            ConfigMessageDialog(
                                title = msgTitle,
                                message = msgBody,
                                onDismiss = { viewModel.dismissConfigMessageDialog() }
                            )
                        } else if (state.activeAnnouncement != null) {
                            val ann = state.activeAnnouncement!!
                            AnnouncementDialog(
                                announcement = ann,
                                onOk = { viewModel.dismissAnnouncement(ann) },
                                onVisit = { url ->
                                    viewModel.dismissAnnouncement(ann)
                                    openExternalUrl(url)
                                },
                                onClose = { viewModel.dismissAnnouncement(ann) }
                            )
                        } else if (state.showWhatsNewDialog) {
                            WhatsNewV16Dialog(onDismiss = { viewModel.dismissWhatsNew() })
                        } else if (state.showWelcomeGiftDialog && !state.account.isPremium) {
                            WelcomeGiftDialog(
                                minutes = state.welcomeGiftMinutes,
                                onDismiss = { viewModel.dismissWelcomeGiftDialog() }
                            )
                        } else if (welcomePending) {
                            WelcomeAboutDialog(
                                onDismiss = {
                                    prefs.markWelcomePopupSeen()
                                    welcomePending = false
                                }
                            )
                        } else if (state.showStatsNoticeDialog) {
                            LaunchedEffect(Unit) {
                                viewModel.markStatsNoticeShown()
                            }
                            StatsNoticeDialog(
                                onGotIt = { viewModel.dismissStatsNotice(turnOff = false) },
                                onTurnOff = { viewModel.dismissStatsNotice(turnOff = true) }
                            )
                        } else if (state.settings.walkthroughSeen && telegramPending) {
                            TelegramCommunityDialog(
                                onJoin = {
                                    telegramPending = false
                                    openExternalUrl("https://t.me/AceInjectorVPN")
                                },
                                onDismiss = { telegramPending = false }
                            )
                        } else if (state.settings.walkthroughSeen && ratePending) {
                            RateAppDialog(
                                onRate = {
                                    ratePending = false
                                    openExternalUrl("https://ace-injector-ssh-v2r-dns-proxy-vpn.en.uptodown.com/android")
                                },
                                onDismiss = { ratePending = false }
                            )
                        }
                    }
                }

                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(durationMillis = 360))
                    ) {
                        AceSplashScreen(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
        if (intent.getBooleanExtra(
                vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.EXTRA_INSTALL_UPDATE,
                false
            )
        ) {
            vpn.aceinjector.pro.by.toxicdeemodder.update.AppUpdater.installReadyApk(this)
        }
    }

    private fun handleOAuthIntent(intent: Intent?) {
        val openRoute = intent?.getStringExtra("ace_open_route")
        if (!openRoute.isNullOrBlank()) {
            viewModel.requestOpenRoute(openRoute)
            intent.removeExtra("ace_open_route")
        }
        val uri: Uri = intent?.data ?: return
        if (uri.scheme == "aceinjector" && uri.host == "auth") {
            viewModel.handleOAuthCallback(uri)
            return
        }
        if (intent.action == Intent.ACTION_VIEW && (uri.scheme == "content" || uri.scheme == "file")) {
            val path = uri.lastPathSegment.orEmpty().lowercase()
            val mime = intent.type.orEmpty().lowercase()
            if (path.endsWith(".acei") || path.endsWith(".json") || mime.contains("acei") || mime.contains("json")) {
                runCatching {
                    contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                }.onSuccess { raw ->
                    if (raw.isNotBlank()) {
                        viewModel.importConfigJson(raw)
                    } else {
                        viewModel.emitToast("Config file is empty")
                    }
                }.onFailure {
                    viewModel.emitToast("Could not open .acei file")
                }
            }
        }
    }
    private fun openExternalUrl(url: String) {
        val uri = Uri.parse(url)
        val ok = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        }.isSuccess
        if (!ok) {
            viewModel.emitToast("Could not open link")
        }
    }
}

@Composable
private fun WelcomeAboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Info, contentDescription = null) },
        title = { Text("Welcome to ACE Injector Pro") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "ACE Injector Pro is a multi-protocol VPN & tunneling tool supporting SSH Direct, WebSocket, SSL/Stunnel, SNI, V2Ray/Xray (including xhttp), SlowDNS, and UDPGW.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Quick Start:\n• Pick a server or import an encrypted .acei config.\n• Choose your Tunnel Method and enter SSH credentials if required.\n• Tap Connect on Home to start the tunnel.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Developers: Toxic Dee Modder (Andile Mtolo) & Joe D'kota\nAlysium Corporation Studios ZA inc., South Africa\nalysium.corporation.studios@gmail.com",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("welcome_dialog_ok")
            ) {
                Text("Get Started")
            }
        }
    )
}

@Composable
private fun TelegramCommunityDialog(
    onJoin: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
        title = { Text("Join Our Telegram") },
        text = {
            Text(
                "Stay updated with the latest ACE Injector Pro releases, configs, tweaks, and community support on Telegram.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onJoin,
                modifier = Modifier.testTag("telegram_dialog_join")
            ) {
                Text("Join Telegram")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("telegram_dialog_close")
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun RateAppDialog(
    onRate: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Star, contentDescription = null) },
        title = { Text("Rate ACE Injector Pro") },
        text = {
            Text(
                "Enjoying ACE Injector Pro? Take a moment to leave a rating and review on Uptodown — your feedback helps us improve!",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onRate,
                modifier = Modifier.testTag("rate_dialog_confirm")
            ) {
                Text("Rate Now")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("rate_dialog_later")
            ) {
                Text("Later")
            }
        }
    )
}

@Composable
private fun AceAppShell(
    state: vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState,
    viewModel: AceViewModel,
    snackbarHostState: SnackbarHostState,
    canAutoStartWalkthrough: Boolean = false
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showTopChrome = topTabs.any { it.route == currentRoute }
    val walkthroughController = rememberWalkthroughController()
    var lastReplayTick by rememberSaveable { mutableStateOf(state.walkthroughReplayTick) }

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.openRouteRequest.collect { target ->
            runCatching { navController.navigate(target) { launchSingleTop = true } }
        }
    }

    // Automatically launch the first-time ID-to-ID walkthrough after onboarding/welcome.
    LaunchedEffect(canAutoStartWalkthrough) {
        if (canAutoStartWalkthrough && !walkthroughController.isActive) {
            runCatching { navigateTab(Routes.HOME) }
            delay(280)
            if (!walkthroughController.isActive) {
                walkthroughController.start(buildAceWalkthroughSteps(state.account.isPremium))
            }
        }
    }

    // Replay the walkthrough whenever requested from Settings -> Walkthrough Guide.
    LaunchedEffect(state.walkthroughReplayTick) {
        if (state.walkthroughReplayTick > lastReplayTick) {
            lastReplayTick = state.walkthroughReplayTick
            runCatching { navigateTab(Routes.HOME) }
            delay(280)
            walkthroughController.start(buildAceWalkthroughSteps(state.account.isPremium))
        }
    }

    CompositionLocalProvider(LocalWalkthroughController provides walkthroughController) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (showTopChrome && !useRail) {
                        NavigationBar {
                            topTabs.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { navigateTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label, maxLines = 1) },
                                    modifier = Modifier
                                        .walkthroughTarget(tab.tag)
                                        .testTag(tab.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showTopChrome && useRail) {
                        NavigationRail {
                            topTabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = currentRoute == tab.route,
                                    onClick = { navigateTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier
                                        .walkthroughTarget(tab.tag)
                                        .testTag(tab.tag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME
                    ) {
                        composable(Routes.HOME) {
                            HomeScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenTunnelMethod = { navController.navigate(Routes.TUNNEL_METHOD) },
                                onOpenLogs = { navController.navigate(Routes.LOGS) },
                                onOpenAi = { navController.navigate("aspire_ai?prompt=") },
                                onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onOpenAccount = { navController.navigate(Routes.ACCOUNT) }
                            )
                        }
                        composable(Routes.PROFILES) {
                            V2RayProfilesScreen(
                                state = state,
                                viewModel = viewModel,
                                onEditProfile = { id ->
                                    val encoded = id?.let { Uri.encode(it) }.orEmpty()
                                    navController.navigate("v2ray_editor?profileId=$encoded")
                                }
                            )
                        }
                        composable(Routes.TOOLS) {
                            ToolsHubScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenHostChecker = { navController.navigate(Routes.HOST_CHECKER) },
                                onOpenLogs = { navController.navigate(Routes.LOGS) },
                                onOpenAspireAi = { navController.navigate("aspire_ai?prompt=") },
                                onOpenDataUsage = { navController.navigate(Routes.DATA_USAGE) },
                                onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                                onOpenV2Ray = { navigateTab(Routes.PROFILES) },
                                onOpenSecurity = { navController.navigate(Routes.ABOUT) }
                            )
                        }
                        composable(Routes.COMMUNITY) {
                            CommunityScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenAccount = { navController.navigate(Routes.ACCOUNT) }
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenAccount = { navController.navigate(Routes.ACCOUNT) },
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onOpenDnsPresets = { navController.navigate(Routes.DNS_PRESETS) },
                                onOpenSplitTunnel = { navController.navigate(Routes.SPLIT_TUNNEL) },
                                onOpenSchedule = { navController.navigate(Routes.SCHEDULE) },
                                onOpenDataAlerts = { navController.navigate(Routes.DATA_ALERTS) },
                                onOpenAppLock = { navController.navigate(Routes.APP_LOCK) },
                                onOpenAbout = { navController.navigate(Routes.ABOUT) }
                            )
                        }

                        composable(Routes.TUNNEL_METHOD) {
                            TunnelMethodScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenV2RayProfiles = { navigateTab(Routes.PROFILES) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(
                            route = Routes.V2RAY_EDITOR,
                            arguments = listOf(navArgument("profileId") { type = NavType.StringType; defaultValue = "" })
                        ) { entry ->
                            val pid = entry.arguments?.getString("profileId")?.takeIf { it.isNotBlank() }
                            V2RayEditorScreen(
                                profileId = pid,
                                state = state,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.HOST_CHECKER) {
                            HostCheckerScreen(
                                state = state,
                                viewModel = viewModel,
                                onAskAi = { prompt ->
                                    navController.navigate("aspire_ai?prompt=${Uri.encode(prompt)}")
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.LOGS) {
                            LogsScreen(
                                state = state,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(
                            route = Routes.ASPIRE_AI,
                            arguments = listOf(navArgument("prompt") { type = NavType.StringType; defaultValue = "" })
                        ) { entry ->
                            val prompt = entry.arguments?.getString("prompt")?.takeIf { it.isNotBlank() }
                            AspireAiScreen(
                                state = state,
                                viewModel = viewModel,
                                initialPrompt = prompt,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.DATA_USAGE) {
                            DataUsageScreen(
                                state = state,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.NOTIFICATIONS) {
                            NotificationsScreen(
                                state = state,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.ACCOUNT) {
                            AccountScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.PREMIUM) {
                            PremiumScreen(
                                state = state,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.SPLIT_TUNNEL) {
                            SplitTunnelScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.DNS_PRESETS) {
                            DnsPresetsScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.SCHEDULE) {
                            ScheduleScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.DATA_ALERTS) {
                            DataAlertsScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.APP_LOCK) {
                            AppLockScreen(
                                state = state,
                                viewModel = viewModel,
                                onOpenPremium = { navController.navigate(Routes.PREMIUM) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable(Routes.ABOUT) {
                            AboutSecurityScreen(
                                checkingUpdate = state.versionChecking,
                                versionStatusText = state.versionStatusText,
                                onCheckUpdate = { viewModel.checkForAppUpdate(manual = true) },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                    }
                }
            }

            LaunchedEffect(walkthroughController.isActive) {
                if (walkthroughController.isActive) {
                    vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.markFeatureSeen(
                        vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.FLAG_WALKTHROUGH_TOUR,
                        true
                    )
                }
            }
            WalkthroughOverlay(
                controller = walkthroughController,
                onComplete = {
                    viewModel.markWalkthroughSeen()
                    viewModel.emitToast("You're all set! Replay anytime in Settings.")
                },
                onSkip = {
                    viewModel.markWalkthroughSeen()
                }
            )
        }
    }
}

@Composable
private fun WhatsNewV16Dialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What's new in v16") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("• Gaming Mode: swipe the Home card for live ping, jitter, and SSH Direct servers.")
                Text("• Auto update: download new versions in the background and install when ready.")
                Text("• Welcome gift: new installs receive free time once.")
                Text("• Config notes now render HTML with Read more.")
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.testTag("whats_new_ok")) { Text("Got it") }
        }
    )
}

@Composable
private fun WelcomeGiftDialog(
    minutes: Int,
    onDismiss: () -> Unit
) {
    val amount = vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.formatMinutes(minutes)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Welcome gift") },
        text = {
            Text(
                vpn.aceinjector.pro.by.toxicdeemodder.data.account.WelcomeGift.dialogMessage(minutes)
                    .ifBlank { "🎁 Welcome to ACE Injector! You've received $amount of free time as a gift." },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("welcome_gift_ok")
            ) { Text("Awesome") }
        }
    )
}

@Composable
private fun UpdateReadyDialog(
    versionName: String,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New version has been downloaded") },
        text = {
            Text(
                "Tap to install ACE Injector v${versionName.ifBlank { "?" }}",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(onClick = onInstall, modifier = Modifier.testTag("install_ready_update_button")) {
                Text("Install")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Later") }
        }
    )
}

@Composable
private fun UpdateRequiredDialog(
    info: vpn.aceinjector.pro.by.toxicdeemodder.data.remote.SupabaseClient.AppVersionInfo,
    checking: Boolean,
    downloading: Boolean,
    progressPercent: Int,
    downloadedBytes: Long,
    totalBytes: Long,
    ready: Boolean,
    onUpdate: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: (() -> Unit)?
) {
    val mandatory = onDismiss == null
    AlertDialog(
        onDismissRequest = { onDismiss?.invoke() },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = !mandatory,
            dismissOnClickOutside = !mandatory
        ),
        icon = { Icon(Icons.Filled.Info, contentDescription = null) },
        title = { Text(info.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(info.message, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Installed: v${BuildConfig.VERSION_NAME} • Latest: v${info.latestVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (downloading || progressPercent > 0) {
                    val mbDone = downloadedBytes / (1024.0 * 1024.0)
                    val mbTotal = totalBytes / (1024.0 * 1024.0)
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { (progressPercent.coerceIn(0, 100) / 100f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = if (totalBytes > 0L) {
                            String.format(java.util.Locale.US, "%d%% • %.1f / %.1f MB", progressPercent, mbDone, mbTotal)
                        } else {
                            String.format(java.util.Locale.US, "%.1f MB downloaded", mbDone)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (ready) {
                    Text(
                        "New version has been downloaded. Tap to install ACE Injector v${info.latestVersion}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (info.resolvedApkUrl.isBlank()) {
                    Text(
                        "Open the download page to get the latest APK. Join us at https://t.me/AceInjectorVPN while store listings catch up.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdate,
                modifier = Modifier.testTag("update_now_button")
            ) {
                Text(
                    when {
                        ready -> "Install"
                        downloading -> "Downloading…"
                        info.resolvedApkUrl.isBlank() -> "Open download page"
                        else -> "Update Now"
                    }
                )
            }
        },
        dismissButton = {
            if (mandatory) {
                TextButton(
                    onClick = onRetry,
                    enabled = !checking,
                    modifier = Modifier.testTag("update_recheck_button")
                ) {
                    Text(if (checking) "Checking…" else "Check Again")
                }
            } else {
                TextButton(
                    onClick = { onDismiss?.invoke() },
                    modifier = Modifier.testTag("update_later_button")
                ) {
                    Text("Later")
                }
            }
        }
    )
}

@Composable
private fun PremiumExpiredDialog(
    onRenew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Star, contentDescription = null) },
        title = { Text("ACE Premium Ended") },
        text = {
            Text(
                "Your ACE Premium has ended. Premium settings were turned off. Renew to restore them.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onRenew,
                modifier = Modifier.testTag("premium_expired_renew_button")
            ) {
                Text("Renew Premium")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("premium_expired_close_button")
            ) {
                Text("Close")
            }
        }
    )
}
