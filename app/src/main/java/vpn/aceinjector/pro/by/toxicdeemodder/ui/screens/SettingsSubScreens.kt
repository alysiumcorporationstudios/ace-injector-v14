package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import android.app.KeyguardManager
import android.content.pm.ApplicationInfo
import android.os.Build
import vpn.aceinjector.pro.by.toxicdeemodder.data.account.PremiumEntitlementManager
import androidx.biometric.BiometricManager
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.SecurityChecker
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectSchedule
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceEmptyState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceSectionLabel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun PremiumRequiredBanner(
    featureName: String,
    onUpgrade: () -> Unit,
    modifier: Modifier = Modifier
) {
    AceCard(modifier = modifier, onClick = onUpgrade) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = AceGold)
            Column(modifier = Modifier.weight(1f)) {
                Text("$featureName requires ACE Premium", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Upgrade to unlock editing and saving these settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AceChip(label = "PRO", color = AceOnGold, containerColor = AceGold)
        }
    }
}

@Composable
fun SplitTunnelScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenPremium: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
    var query by remember { mutableStateOf("") }
    var bypassMode by remember(state.settings.splitBypassMode) { mutableStateOf(state.settings.splitBypassMode) }
    var selected by remember(state.settings.splitApps) { mutableStateOf(state.settings.splitApps) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(0)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { pm.getApplicationLabel(it).toString() to it.packageName }
                .sortedBy { it.first.lowercase() }
        }
        loading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { it.first.contains(query, ignoreCase = true) || it.second.contains(query, ignoreCase = true) }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AceScreenHeader(
                title = "Split Tunneling",
                subtitle = "${selected.size} app(s) selected",
                onBack = onBack,
                trailing = {
                    Button(
                        onClick = {
                            if (isPremium) {
                                viewModel.updateSplitTunnel(bypassMode, selected)
                                onBack()
                            } else {
                                onOpenPremium()
                            }
                        },
                        enabled = isPremium,
                        modifier = Modifier.testTag("save_split_tunnel_button")
                    ) { Text("Save") }
                }
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isPremium) {
                    PremiumRequiredBanner("Split Tunneling", onOpenPremium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = bypassMode, onClick = { bypassMode = true }, enabled = isPremium, label = { Text("Bypass selected") })
                    FilterChip(selected = !bypassMode, onClick = { bypassMode = false }, enabled = isPremium, label = { Text("Only selected") })
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search installed apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("split_tunnel_search")
                )
            }
            Spacer(Modifier.height(8.dp))
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.second }) { (label, pkg) ->
                        val checked = pkg in selected
                        AceCard(
                            onClick = {
                                if (isPremium) selected = if (checked) selected - pkg else selected + pkg
                                else viewModel.emitToast("Split tunneling is an ACE Premium feature.")
                            }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Checkbox(
                                    checked = isPremium && checked,
                                    enabled = isPremium,
                                    onCheckedChange = {
                                        if (isPremium) selected = if (it) selected + pkg else selected - pkg
                                    }
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.titleSmall)
                                    Text(pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DnsPresetsScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenPremium: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
    var primary by remember { mutableStateOf(state.settings.dnsPrimary) }
    var secondary by remember { mutableStateOf(state.settings.dnsSecondary) }

    LaunchedEffect(Unit) {
        if (state.dnsPresets.isEmpty() && state.supabaseConfigured) {
            viewModel.refreshDnsPresets()
        }
    }

    val builtins = remember {
        listOf(
            Triple("Cloudflare (Fast)", "1.1.1.1", "1.0.0.1"),
            Triple("Google DNS", "8.8.8.8", "8.8.4.4"),
            Triple("Quad9 (Privacy)", "9.9.9.9", "149.112.112.112"),
            Triple("AdGuard (AdBlock)", "94.140.14.14", "94.140.15.15")
        )
    }
    val ipv4Regex = remember { Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$") }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AceScreenHeader(
                title = "DNS Presets",
                subtitle = "Current: ${state.settings.dnsPrimary} / ${state.settings.dnsSecondary}",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { viewModel.refreshDnsPresets() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh presets")
                    }
                }
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isPremium) {
                    item { PremiumRequiredBanner("Custom DNS Presets", onOpenPremium) }
                }
                item {
                    AceCard {
                        Text("Custom DNS", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = primary,
                                onValueChange = { primary = it },
                                enabled = isPremium,
                                label = { Text("Primary IPv4") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = secondary,
                                onValueChange = { secondary = it },
                                enabled = isPremium,
                                label = { Text("Secondary IPv4") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (!ipv4Regex.matches(primary.trim())) {
                                    viewModel.emitToast("Enter a valid primary IPv4 address")
                                } else if (secondary.isNotBlank() && !ipv4Regex.matches(secondary.trim())) {
                                    viewModel.emitToast("Enter a valid secondary IPv4 address")
                                } else {
                                    viewModel.applyDns(primary, secondary)
                                }
                            },
                            enabled = isPremium,
                            modifier = Modifier.fillMaxWidth().testTag("apply_custom_dns_button")
                        ) { Text("Apply DNS") }
                    }
                }

                item {
                    AceInlineBannerCard(
                        isPremium = state.account.isPremium,
                        adsInitialized = state.adState.initialized
                    )
                }

                item { AceSectionLabel("Built-in Presets") }
                items(builtins) { (name, p, s) ->
                    AceCard(
                        onClick = {
                            primary = p
                            secondary = s
                            viewModel.applyDns(p, s)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(name, style = MaterialTheme.typography.titleSmall)
                                Text("$p • $s", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (state.settings.dnsPrimary == p) {
                                AceChip(label = "ACTIVE", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }

                if (state.dnsPresets.isNotEmpty()) {
                    item { AceSectionLabel("Synced from ACE Cloud") }
                    items(state.dnsPresets, key = { it.id }) { preset ->
                        AceCard(
                            onClick = {
                                primary = preset.primary
                                secondary = preset.secondary
                                viewModel.applyDns(preset.primary, preset.secondary)
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(preset.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${preset.primary} / ${preset.secondary} — ${preset.description}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AceChip(label = preset.kind.uppercase(), color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ScheduleScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenPremium: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (isPremium) showAdd = true
                    else viewModel.emitToast("Scheduled connects require ACE Premium.")
                },
                containerColor = if (isPremium) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (isPremium) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("add_schedule_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Add schedule")
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AceScreenHeader(
                title = "Scheduled Connects",
                subtitle = "Up to 5 automated reminders",
                onBack = onBack
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isPremium) {
                    item { PremiumRequiredBanner("Scheduled Connects", onOpenPremium) }
                }
                if (state.schedules.isEmpty()) {
                    item {
                        AceEmptyState(
                            icon = Icons.Filled.Refresh,
                            title = "No schedules yet",
                            body = "Create up to 5 daily connect/disconnect schedules."
                        )
                    }
                } else {
                    items(state.schedules, key = { it.id }) { sch ->
                        AceCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${sch.formatConnect()} → ${sch.formatDisconnect()}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    val dayNames = listOf(1 to "M", 2 to "T", 3 to "W", 4 to "T", 5 to "F", 6 to "S", 7 to "S")
                                    val label = dayNames.filter { it.first in sch.days }.joinToString(" ") { it.second }
                                    Text(
                                        label.ifBlank { "No days selected" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = isPremium && sch.enabled,
                                    enabled = isPremium,
                                    onCheckedChange = { viewModel.toggleSchedule(sch.id, it) }
                                )
                                IconButton(onClick = { viewModel.deleteSchedule(sch.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete schedule")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var ch by remember { mutableIntStateOf(8) }
        var cm by remember { mutableIntStateOf(0) }
        var hasDisc by remember { mutableStateOf(false) }
        var dh by remember { mutableIntStateOf(22) }
        var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New Schedule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Connect hour: %02d:%02d".format(ch, cm), style = MaterialTheme.typography.labelLarge)
                    Slider(value = ch.toFloat(), onValueChange = { ch = it.toInt() }, valueRange = 0f..23f)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Disconnect time")
                        Switch(checked = hasDisc, onCheckedChange = { hasDisc = it })
                    }
                    if (hasDisc) {
                        Text("Disconnect hour: %02d:00".format(dh), style = MaterialTheme.typography.labelLarge)
                        Slider(value = dh.toFloat(), onValueChange = { dh = it.toInt() }, valueRange = 0f..23f)
                    }
                    Text("Days", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun").forEach { (d, name) ->
                            FilterChip(
                                selected = d in days,
                                onClick = { days = if (d in days) days - d else days + d },
                                label = { Text(name) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addSchedule(
                            ConnectSchedule(
                                connectHour = ch,
                                connectMinute = cm,
                                hasDisconnect = hasDisc,
                                disconnectHour = dh,
                                disconnectMinute = 0,
                                days = days.ifEmpty { setOf(1, 2, 3, 4, 5) },
                                enabled = true
                            )
                        )
                        showAdd = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun DataAlertsScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenPremium: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val s = state.settings
    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
    val displayDailyMb = if (isPremium) s.dailyAlertMb else 0
    val displayMonthlyGb = if (isPremium) s.monthlyAlertGb else 0
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AceScreenHeader(
                title = "Data Alerts",
                subtitle = "Set daily MB & monthly GB caps",
                onBack = onBack
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isPremium) {
                    PremiumRequiredBanner("Data Alerts", onOpenPremium)
                }
                AceCard {
                    Text(
                        "Daily alert: ${if (displayDailyMb == 0) "Off" else "$displayDailyMb MB"}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Slider(
                        value = displayDailyMb.toFloat(),
                        onValueChange = { viewModel.updateIntPref("daily_alert_mb", (it.toInt() / 64) * 64) },
                        valueRange = 0f..2048f,
                        enabled = isPremium
                    )
                    Text(
                        "0 disables daily warnings. Max 2048 MB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AceCard {
                    Text(
                        "Monthly alert: ${if (displayMonthlyGb == 0) "Off" else "$displayMonthlyGb GB"}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Slider(
                        value = displayMonthlyGb.toFloat(),
                        onValueChange = { viewModel.updateIntPref("monthly_alert_gb", it.toInt()) },
                        valueRange = 0f..100f,
                        enabled = isPremium
                    )
                    Text(
                        "Displays a progress cap on the Data Usage screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AppLockScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenPremium: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ace = LocalAceColors.current
    val isPremium = remember(state.account) { PremiumEntitlementManager.isPremiumEffective(context) }
    val bioReady = remember {
        val bm = BiometricManager.from(context)
        bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }
    val keyguardSecure = remember {
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AceScreenHeader(
                title = "App Lock & Privacy",
                subtitle = "Protect access & mask recents preview",
                onBack = onBack
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isPremium) {
                    PremiumRequiredBanner("App Lock & Privacy", onOpenPremium)
                }
                AceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable App Lock", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (bioReady || keyguardSecure) "Device biometric / screen lock available"
                                else "Set a screen lock in Android Settings first",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (bioReady || keyguardSecure) ace.success else ace.warning
                            )
                        }
                        Switch(
                            checked = isPremium && state.settings.appLockEnabled,
                            onCheckedChange = { viewModel.updateBoolPref("app_lock", it) },
                            enabled = isPremium && (bioReady || keyguardSecure || state.settings.appLockEnabled)
                        )
                    }
                }
                AceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hide in Recents (FLAG_SECURE)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Blocks screenshots and blurs app preview in Android recents switcher",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isPremium && state.settings.hideRecents,
                            onCheckedChange = { viewModel.updateBoolPref("hide_recents", it) },
                            enabled = isPremium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AboutSecurityScreen(
    checkingUpdate: Boolean = false,
    versionStatusText: String? = null,
    onCheckUpdate: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val ace = LocalAceColors.current
    var report by remember { mutableStateOf(SecurityChecker.runChecks(context)) }
    var docTitle by remember { mutableStateOf<String?>(null) }
    var docBody by remember { mutableStateOf("") }

    fun openAsset(title: String, assetName: String) {
        docTitle = title
        docBody = runCatching {
            context.assets.open(assetName).bufferedReader().use { it.readText() }
        }.getOrElse { "Could not load $assetName" }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AceScreenHeader(
                title = "About & Security",
                subtitle = "ACE Injector Pro v15.0",
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { report = SecurityChecker.runChecks(context) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Re-run security check")
                    }
                }
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    AceCard {
                        Text("ACE Injector Pro v15", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Multi-protocol tunnel client with encrypted profile vault, live diagnostics, and adaptive controls.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("Developers & Credits", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(2.dp))
                        Text("Toxic Dee Modder (Andile Mtolo) & Joe D'kota", style = MaterialTheme.typography.bodySmall)
                        Text("Alysium Corporation Studios ZA inc., South Africa", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("alysium.corporation.studios@gmail.com", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse("https://t.me/AceInjectorVPN")
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Telegram") }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse("https://ace-injector-ssh-v2r-dns-proxy-vpn.en.uptodown.com/android")
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Rate App") }
                        }
                        Spacer(Modifier.height(8.dp))
                        androidx.compose.material3.Button(
                            onClick = onCheckUpdate,
                            enabled = !checkingUpdate,
                            modifier = Modifier.fillMaxWidth().testTag("about_check_updates_button")
                        ) {
                            Text(if (checkingUpdate) "Checking for updates…" else "Check for Updates")
                        }
                        if (!versionStatusText.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                versionStatusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item { AceSectionLabel("Security Integrity Check") }
                items(report) { item ->
                    AceCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (item.passed) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                contentDescription = if (item.passed) "Passed" else "Warning",
                                tint = if (item.passed) ace.success else ace.warning
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall)
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                item { AceSectionLabel("Legal & Open Source") }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { openAsset("License", "LICENSE") }, modifier = Modifier.weight(1f)) {
                            Text("License")
                        }
                        OutlinedButton(onClick = { openAsset("Privacy Policy", "PRIVACY") }, modifier = Modifier.weight(1f)) {
                            Text("Privacy")
                        }
                        OutlinedButton(onClick = { openAsset("Notices", "THIRD_PARTY_NOTICES.txt") }, modifier = Modifier.weight(1f)) {
                            Text("Notices")
                        }
                    }
                }
            }
        }
    }

    docTitle?.let { title ->
        AlertDialog(
            onDismissRequest = { docTitle = null },
            title = { Text(title) },
            text = {
                Box(modifier = Modifier.height(340.dp).verticalScroll(rememberScrollState())) {
                    Text(docBody, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                }
            },
            confirmButton = {
                Button(onClick = { docTitle = null }) { Text("Close") }
            }
        )
    }
}
