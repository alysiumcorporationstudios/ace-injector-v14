package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import androidx.core.text.HtmlCompat
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.LogLevel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceEmptyState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceFeatureIcon
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceSectionLabel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ExportConfigDialog
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.ExportConfigOptions
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.RichTextFormatter
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceBlue
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceCyan
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AcePurple
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors

@Composable
fun ToolsHubScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenHostChecker: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAspireAi: () -> Unit,
    onOpenDataUsage: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenV2Ray: () -> Unit,
    onOpenSecurity: () -> Unit
) {
    val context = LocalContext.current
    val ace = LocalAceColors.current
    val unreadCount = remember(state.notifications) { state.notifications.count { !it.isRead } }

    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportOptions by remember { mutableStateOf<ExportConfigOptions?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { raw ->
                if (raw.isNotBlank()) viewModel.importConfigJson(raw)
                else viewModel.emitToast("Selected file is empty")
            }.onFailure {
                viewModel.emitToast("Could not read file")
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val opts = pendingExportOptions
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.exportConfigJson(opts).toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                viewModel.emitToast(".acei config exported (encrypted)")
            }.onFailure {
                viewModel.emitToast("Could not write .acei file")
            }
        }
        pendingExportOptions = null
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                AceScreenHeader(
                    title = "Tools",
                    subtitle = "Diagnostics, logs, usage analytics & config files"
                )
            }
            item { AceSectionLabel("Network & Diagnostics") }
            item {
                ToolRowCard(
                    icon = Icons.Filled.NetworkCheck,
                    tint = AceBlue,
                    title = "Host Checker Pro",
                    subtitle = "Probe bug hosts, DNS resolution, status codes & headers",
                    tag = "tool_host_checker",
                    onClick = onOpenHostChecker
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Filled.Terminal,
                    tint = AceGreen,
                    title = "Live Tunnel Logs",
                    subtitle = "${state.logs.size} events • ${if (state.settings.redactLogs) "IP redaction ON" else "Full output"}",
                    tag = "tool_logs",
                    onClick = onOpenLogs
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Filled.AutoAwesome,
                    tint = AceGold,
                    title = "ASPIRE AI Assistant",
                    subtitle = "Diagnose payloads, HTTP errors & tunnel configs",
                    showStar = !state.account.isPremium,
                    tag = "tool_aspire_ai",
                    onClick = onOpenAspireAi
                )
            }

            item {
                AceInlineBannerCard(
                    isPremium = state.account.isPremium,
                    adsInitialized = state.adState.initialized
                )
            }
            item { AceSectionLabel("Analytics & Alerts") }
            item {
                ToolRowCard(
                    icon = Icons.Filled.BarChart,
                    tint = AcePurple,
                    title = "Data Usage & Wrap",
                    subtitle = "Daily bar charts, streak & top servers",
                    tag = "tool_data_usage",
                    onClick = onOpenDataUsage
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Filled.Notifications,
                    tint = if (unreadCount > 0) ace.warning else AceCyan,
                    title = "Notifications Inbox",
                    subtitle = if (unreadCount > 0) "$unreadCount unread updates" else "Updates, account & server alerts",
                    tag = "tool_notifications",
                    onClick = onOpenNotifications
                )
            }

            item { AceSectionLabel("Configs & Vault") }
            item {
                ToolRowCard(
                    icon = Icons.Filled.Public,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "V2Ray / Xray Profiles",
                    subtitle = "${state.v2rayProfiles.size} encrypted profiles",
                    tag = "tool_v2ray",
                    onClick = onOpenV2Ray
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    AceCard(
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f).testTag("tool_import_config")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = "Import config", tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text("Import Config", style = MaterialTheme.typography.titleSmall)
                        Text(".acei / JSON via SAF", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AceCard(
                        onClick = {
                            if (state.settings.configLocked) {
                                viewModel.emitToast("Locked configurations cannot be exported.")
                            } else {
                                showExportDialog = true
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("tool_export_config")
                    ) {
                        Icon(Icons.Filled.Upload, contentDescription = "Export config", tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text("Export Config", style = MaterialTheme.typography.titleSmall)
                        Text("Encrypted .acei", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                ToolRowCard(
                    icon = Icons.Filled.Security,
                    tint = ace.success,
                    title = "Device Security Check",
                    subtitle = "Root, build tag, debugger & keystore vault status",
                    tag = "tool_security",
                    onClick = onOpenSecurity
                )
            }
        }
    }

    if (showExportDialog) {
        ExportConfigDialog(
            initialName = state.settings.activeServerName.ifBlank { state.settings.tunnelMethod.shortLabel },
            initialMethod = state.settings.tunnelMethod,
            initialMessage = state.settings.configMessage,
            onDismiss = { showExportDialog = false },
            onExport = { opts ->
                showExportDialog = false
                pendingExportOptions = opts
                val safeName = opts.name.replace(Regex("[^a-zA-Z0-9._-]+"), "-").trim('-').ifBlank { "ace-config" }
                exportLauncher.launch("$safeName.acei")
            }
        )
    }
}

@Composable
private fun ToolRowCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    showStar: Boolean = false,
    tag: String,
    onClick: () -> Unit
) {
    AceCard(
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            AceFeatureIcon(icon = icon, tint = tint, showStar = showStar)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun HostCheckerScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onAskAi: (String) -> Unit,
    onBack: () -> Unit
) {
    val ace = LocalAceColors.current
    val clipboard = LocalClipboardManager.current
    var host by remember { mutableStateOf(state.settings.sniHost.ifBlank { "example.com" }) }
    var method by remember { mutableStateOf("GET") }
    var direct by remember { mutableStateOf(true) }
    var proxy by remember {
        mutableStateOf(
            if (state.settings.proxyHost.isNotBlank()) "${state.settings.proxyHost}:${state.settings.proxyPort}" else ""
        )
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "Host Checker Pro",
                subtitle = "Live HTTP / DNS / proxy probe",
                onBack = onBack
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AceCard {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text("Bug host or URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("host_checker_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("HTTP Method", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("GET", "HEAD", "POST", "OPTIONS", "PUT").forEach { m ->
                                FilterChip(
                                    selected = method == m,
                                    onClick = { method = m },
                                    label = { Text(m) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Direct request (bypass proxy)", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = direct, onCheckedChange = { direct = it })
                        }
                        if (!direct) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = proxy,
                                onValueChange = { proxy = it },
                                label = { Text("HTTP Proxy (host:port)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { viewModel.runHostCheck(host, method, proxy, direct) },
                            enabled = !state.hostChecking,
                            modifier = Modifier.fillMaxWidth().testTag("run_host_check_button")
                        ) {
                            if (state.hostChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Checking…")
                            } else {
                                Text("Check Host")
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

                state.hostResult?.let { result ->
                    item {
                        val statusColor = when {
                            result.statusCode in 200..299 -> ace.success
                            result.statusCode in 300..399 -> ace.warning
                            else -> ace.danger
                        }
                        AceCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(result.host, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "DNS: ${result.resolvedIp.ifBlank { "unresolved" }} • ${result.latencyMs} ms",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AceChip(
                                    label = if (result.statusCode > 0) "HTTP ${result.statusCode}" else "FAILED",
                                    color = statusColor
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = result.logs.joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(result.logs.joinToString("\n")))
                                        viewModel.emitToast("Host logs copied")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy")
                                }
                                Button(
                                    onClick = {
                                        onAskAi("Help me diagnose this host check result:\n${result.logs.take(12).joinToString("\n")}")
                                    },
                                    modifier = Modifier.weight(1f).testTag("host_ask_ai_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Ask AI")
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
fun LogsScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onBack: () -> Unit
) {
    val ace = LocalAceColors.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    LaunchedEffect(state.logs.size) {
        if (state.logs.isNotEmpty()) {
            listState.animateScrollToItem(state.logs.lastIndex)
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "Live Tunnel Logs",
                subtitle = "${state.logs.size} lines",
                onBack = onBack,
                trailing = {
                    Row {
                        IconButton(
                            onClick = {
                                val raw = state.logs.joinToString("\n") {
                                    val plain = HtmlCompat.fromHtml(it.message, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
                                    "[${it.timestamp}] ${it.level.name}: $plain"
                                }
                                clipboard.setText(AnnotatedString(raw))
                                viewModel.emitToast("Logs copied")
                            },
                            modifier = Modifier.testTag("copy_logs_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy all logs")
                        }
                        IconButton(
                            onClick = { viewModel.clearLogs() },
                            modifier = Modifier.testTag("clear_logs_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear logs")
                        }
                    }
                }
            )
            AceCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Redact IPs & credentials", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Hides IPv4 addresses and tokens from newly recorded lines",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.redactLogs,
                        onCheckedChange = { viewModel.updateBoolPref("redact_logs", it) }
                    )
                }
            }
            AceInlineBannerCard(
                isPremium = state.account.isPremium,
                adsInitialized = state.adState.initialized,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(state.logs, key = { it.id }) { entry ->
                    val levelColor = when (entry.level) {
                        LogLevel.SUCCESS -> ace.success
                        LogLevel.WARNING -> ace.warning
                        LogLevel.ERROR -> ace.danger
                        LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = entry.timestamp,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val rendered = remember(entry.message, levelColor) {
                            htmlToAnnotatedString(entry.message, levelColor)
                        }
                        Text(
                            text = rendered,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = levelColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun htmlToAnnotatedString(html: String, defaultColor: Color): AnnotatedString {
    if (!html.contains('<')) return AnnotatedString(html)
    val spanned: Spanned = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
    return buildAnnotatedString {
        append(spanned.toString())
        spanned.getSpans(0, spanned.length, StyleSpan::class.java).forEach { span ->
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < end) {
                when (span.style) {
                    Typeface.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                    Typeface.BOLD_ITALIC -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                }
            }
        }
        spanned.getSpans(0, spanned.length, ForegroundColorSpan::class.java).forEach { span ->
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < end) {
                val c = Color(span.foregroundColor)
                addStyle(SpanStyle(color = if (c.alpha == 0f) defaultColor else c), start, end)
            }
        }
        spanned.getSpans(0, spanned.length, RelativeSizeSpan::class.java).forEach { span ->
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < end) {
                val factor = span.sizeChange.coerceIn(0.85f, 1.35f)
                addStyle(SpanStyle(fontSize = factor.em), start, end)
            }
        }
    }
}

@Composable
fun AspireAiScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    initialPrompt: String?,
    onOpenPremium: () -> Unit,
    onBack: () -> Unit
) {
    val ace = LocalAceColors.current
    var input by remember(initialPrompt) { mutableStateOf(initialPrompt.orEmpty()) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.chatMessages.size) {
        if (state.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.chatMessages.lastIndex)
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "ASPIRE AI",
                subtitle = "Tunnel & payload troubleshooting assistant",
                onBack = onBack
            )

            val isPremium = state.account.isPremium

            if (!isPremium) {
                AceCard(
                    onClick = onOpenPremium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AceGold)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Premium Feature", style = MaterialTheme.typography.titleSmall, color = ace.warning)
                            Text(
                                "Upgrade to ACE Premium to unlock ASPIRE AI troubleshooting.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AceChip(label = "PRO", color = AceGold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenPremium,
                        modifier = Modifier.fillMaxWidth().testTag("aspire_ai_upgrade_button")
                    ) {
                        Text("Upgrade to ACE Premium")
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.chatMessages.isEmpty()) {
                    item {
                        AceEmptyState(
                            icon = Icons.Filled.AutoAwesome,
                            title = "Ask ASPIRE AI",
                            body = "Paste a payload error, HTTP status code, or V2Ray JSON snippet for quick troubleshooting guidance."
                        )
                    }
                    item {
                        val samples = listOf(
                            "Why does my WebSocket payload return HTTP 400?",
                            "Best SNI settings for SSL/TLS tunnel?",
                            "How to import a VLESS REALITY share link?"
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            samples.forEach { sample ->
                                OutlinedButton(
                                    onClick = {
                                        if (isPremium) input = sample else onOpenPremium()
                                    },
                                    enabled = isPremium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(sample, maxLines = 1)
                                }
                            }
                        }
                    }
                } else {
                    items(state.chatMessages, key = { it.id }) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 310.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (msg.isUser) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .border(
                                        1.dp,
                                        if (msg.isUser) Color.Transparent else MaterialTheme.colorScheme.outline,
                                        RoundedCornerShape(16.dp)
                                    )
                                    .padding(12.dp)
                            ) {
                                if (msg.isUser) {
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    val codeBg = MaterialTheme.colorScheme.surfaceVariant
                                    val linkColor = MaterialTheme.colorScheme.primary
                                    val headingColor = MaterialTheme.colorScheme.onSurface
                                    val formatted = remember(msg.text, codeBg, linkColor, headingColor) {
                                        RichTextFormatter.parseMarkdown(
                                            raw = msg.text,
                                            codeBackground = codeBg,
                                            linkColor = linkColor,
                                            headingColor = headingColor
                                        )
                                    }
                                    Text(
                                        text = formatted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (isPremium) input = it },
                    enabled = isPremium,
                    placeholder = {
                        Text(
                            if (isPremium) "Ask about payloads, DNS, V2Ray…"
                            else "ACE Premium required"
                        )
                    },
                    maxLines = 3,
                    modifier = Modifier.weight(1f).testTag("aspire_ai_input")
                )
                IconButton(
                    onClick = {
                        if (!isPremium) {
                            onOpenPremium()
                            return@IconButton
                        }
                        val prompt = input.trim()
                        if (prompt.isNotBlank()) {
                            input = ""
                            viewModel.sendChat(prompt)
                        }
                    },
                    enabled = isPremium && !state.chatStreaming && input.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isPremium && input.isNotBlank()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .testTag("aspire_ai_send_button")
                ) {
                    if (state.chatStreaming) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send prompt",
                            tint = if (isPremium && input.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
