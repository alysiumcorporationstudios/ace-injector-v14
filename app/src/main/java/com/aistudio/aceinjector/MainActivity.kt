package com.aistudio.aceinjector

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aistudio.aceinjector.ui.AceViewModel
import com.aistudio.aceinjector.ui.components.AdPrivacyConsentDialog
import com.aistudio.aceinjector.ui.screens.AboutSecurityScreen
import com.aistudio.aceinjector.ui.screens.AccountScreen
import com.aistudio.aceinjector.ui.screens.AppLockScreen
import com.aistudio.aceinjector.ui.screens.AspireAiScreen
import com.aistudio.aceinjector.ui.screens.CommunityScreen
import com.aistudio.aceinjector.ui.screens.DataAlertsScreen
import com.aistudio.aceinjector.ui.screens.DataUsageScreen
import com.aistudio.aceinjector.ui.screens.DnsPresetsScreen
import com.aistudio.aceinjector.ui.screens.HomeScreen
import com.aistudio.aceinjector.ui.screens.HostCheckerScreen
import com.aistudio.aceinjector.ui.screens.LogsScreen
import com.aistudio.aceinjector.ui.screens.NotificationsScreen
import com.aistudio.aceinjector.ui.screens.OnboardingScreen
import com.aistudio.aceinjector.ui.screens.PremiumScreen
import com.aistudio.aceinjector.ui.screens.ScheduleScreen
import com.aistudio.aceinjector.ui.screens.SettingsScreen
import com.aistudio.aceinjector.ui.screens.SplitTunnelScreen
import com.aistudio.aceinjector.ui.screens.ToolsHubScreen
import com.aistudio.aceinjector.ui.screens.TunnelMethodScreen
import com.aistudio.aceinjector.ui.screens.V2RayEditorScreen
import com.aistudio.aceinjector.ui.screens.V2RayProfilesScreen
import com.aistudio.aceinjector.ui.theme.AceInjectorTheme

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
        com.nusantara.injector.account.PremiumPaywall.setHandler { _, feature, _ ->
            viewModel.emitToast("$feature requires ACE Premium")
            viewModel.requestOpenRoute(Routes.PREMIUM)
        }
        handleOAuthIntent(intent)

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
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
                    AceAppShell(
                        state = state,
                        viewModel = viewModel,
                        snackbarHostState = snackbarHostState
                    )
                    if (state.showAdConsentDialog && !state.account.isPremium) {
                        AdPrivacyConsentDialog(
                            onAcceptPersonalized = { viewModel.saveAdConsent(granted = true) },
                            onUseContextual = { viewModel.saveAdConsent(granted = false) }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthIntent(intent)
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
}

@Composable
private fun AceAppShell(
    state: com.aistudio.aceinjector.ui.AceUiState,
    viewModel: AceViewModel,
    snackbarHostState: SnackbarHostState
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showTopChrome = topTabs.any { it.route == currentRoute }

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
                                modifier = Modifier.testTag(tab.tag)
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
                                modifier = Modifier.testTag(tab.tag)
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
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
