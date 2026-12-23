package com.aistudio.aceinjector.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aistudio.aceinjector.data.core.NetworkInspector
import com.aistudio.aceinjector.data.model.UsageDay
import com.aistudio.aceinjector.ui.AceUiState
import com.aistudio.aceinjector.ui.AceViewModel
import com.aistudio.aceinjector.ui.components.AceCard
import com.aistudio.aceinjector.ui.components.AceChip
import com.aistudio.aceinjector.ui.components.AceEmptyState
import com.aistudio.aceinjector.ui.components.AceHeroCard
import com.aistudio.aceinjector.ui.components.AceInlineBannerCard
import com.aistudio.aceinjector.ui.components.AceScreenHeader
import com.aistudio.aceinjector.ui.components.AceSectionLabel
import com.aistudio.aceinjector.ui.theme.AceChartBaseline
import com.aistudio.aceinjector.ui.theme.AceChartDown
import com.aistudio.aceinjector.ui.theme.AceChartUp
import com.aistudio.aceinjector.ui.theme.AceGold
import com.aistudio.aceinjector.ui.theme.AceHeroSub
import com.aistudio.aceinjector.ui.theme.AceTypeAccount
import com.aistudio.aceinjector.ui.theme.AceTypeAlert
import com.aistudio.aceinjector.ui.theme.AceTypePromo
import com.aistudio.aceinjector.ui.theme.AceTypeServer
import com.aistudio.aceinjector.ui.theme.AceTypeUpdate
import com.aistudio.aceinjector.ui.theme.LocalAceColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun DataUsageScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onBack: () -> Unit
) {
    val ace = LocalAceColors.current
    val periods = listOf("Today", "Yesterday", "This week", "This month", "Last month", "Last 30 days", "All time")
    var selectedPeriod by remember { mutableStateOf("Last 30 days") }
    var chartDays by remember { mutableIntStateOf(7) }
    var showWrap by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val filteredDays = remember(state.usageDays, selectedPeriod) {
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        val cal = Calendar.getInstance()
        val today = fmt.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = fmt.format(cal.time)
        val monthNow = today.substring(0, 6)
        val lastMonthCal = Calendar.getInstance().apply { add(Calendar.MONTH, -1) }
        val lastMonth = fmt.format(lastMonthCal.time).substring(0, 6)
        val weekCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -6) }
        val weekMin = fmt.format(weekCal.time)
        val thirtyCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -29) }
        val thirtyMin = fmt.format(thirtyCal.time)

        when (selectedPeriod) {
            "Today" -> state.usageDays.filter { it.dateKey == today }
            "Yesterday" -> state.usageDays.filter { it.dateKey == yesterday }
            "This week" -> state.usageDays.filter { it.dateKey >= weekMin }
            "This month" -> state.usageDays.filter { it.dateKey.startsWith(monthNow) }
            "Last month" -> state.usageDays.filter { it.dateKey.startsWith(lastMonth) }
            "Last 30 days" -> state.usageDays.filter { it.dateKey >= thirtyMin }
            else -> state.usageDays
        }
    }

    val totalRx = filteredDays.sumOf { it.rxBytes }
    val totalTx = filteredDays.sumOf { it.txBytes }
    val totalBytes = totalRx + totalTx
    val totalDurMs = filteredDays.sumOf { it.durationMs }
    val totalSessions = filteredDays.sumOf { it.sessions }

    val chartSeries = remember(state.usageDays, chartDays) {
        val map = state.usageDays.associateBy { it.dateKey }
        val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
        (chartDays - 1 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -offset) }
            val key = fmt.format(cal.time)
            map[key] ?: UsageDay(key)
        }
    }

    val monthlyLimitGb = state.settings.monthlyAlertGb
    val monthBytes = remember(state.usageDays) {
        val monthKey = SimpleDateFormat("yyyyMM", Locale.US).format(Date())
        state.usageDays.filter { it.dateKey.startsWith(monthKey) }.sumOf { it.totalBytes }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "Data Usage",
                subtitle = "Real session totals from TrafficStats",
                onBack = onBack,
                trailing = {
                    Row {
                        IconButton(
                            onClick = { showWrap = true },
                            modifier = Modifier.testTag("open_monthly_wrap_button")
                        ) {
                            Icon(Icons.Filled.CalendarMonth, contentDescription = "Monthly wrap")
                        }
                        IconButton(
                            onClick = { confirmClear = true },
                            modifier = Modifier.testTag("clear_usage_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear history", tint = ace.danger)
                        }
                    }
                }
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AceHeroCard {
                        Text(selectedPeriod.uppercase(), style = MaterialTheme.typography.labelMedium, color = AceHeroSub)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            NetworkInspector.formatBytes(totalBytes),
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Column {
                                Text("DOWNLOAD", style = MaterialTheme.typography.labelSmall, color = AceHeroSub)
                                Text(NetworkInspector.formatBytes(totalRx), style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                            Column {
                                Text("UPLOAD", style = MaterialTheme.typography.labelSmall, color = AceHeroSub)
                                Text(NetworkInspector.formatBytes(totalTx), style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                            Column {
                                Text("TIME", style = MaterialTheme.typography.labelSmall, color = AceHeroSub)
                                Text(NetworkInspector.formatDuration(totalDurMs), style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        periods.forEach { p ->
                            FilterChip(
                                selected = selectedPeriod == p,
                                onClick = { selectedPeriod = p },
                                label = { Text(p) }
                            )
                        }
                    }
                }

                item {
                    AceInlineBannerCard(
                        isPremium = state.account.isPremium,
                        adsInitialized = state.adState.initialized
                    )
                }

                item {
                    AceCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Daily traffic", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = chartDays == 7,
                                    onClick = { chartDays = 7 },
                                    label = { Text("7d") }
                                )
                                FilterChip(
                                    selected = chartDays == 30,
                                    onClick = { chartDays = 30 },
                                    label = { Text("30d") }
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        UsageBarChart(series = chartSeries)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            LegendDot(color = AceChartDown, label = "Download")
                            LegendDot(color = AceChartUp, label = "Upload")
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StatMiniCard("Sessions", totalSessions.toString(), Modifier.weight(1f))
                        StatMiniCard("Active days", filteredDays.count { it.sessions > 0 }.toString(), Modifier.weight(1f))
                        val avg = if (filteredDays.isEmpty()) 0L else totalBytes / filteredDays.size
                        StatMiniCard("Daily avg", NetworkInspector.formatBytes(avg), Modifier.weight(1f))
                    }
                }

                if (monthlyLimitGb > 0) {
                    item {
                        val limitBytes = monthlyLimitGb.toLong() * 1_073_741_824L
                        val pct = (monthBytes.toFloat() / limitBytes.toFloat()).coerceIn(0f, 1f)
                        AceCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Monthly alert cap", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${NetworkInspector.formatBytes(monthBytes)} / $monthlyLimitGb GB",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pct >= 0.9f) ace.danger else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                color = if (pct >= 0.9f) ace.danger else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                item { AceSectionLabel("Top Servers") }
                if (state.usageServers.isEmpty()) {
                    item {
                        AceEmptyState(
                            icon = Icons.Filled.BarChart,
                            title = "No recorded sessions yet",
                            body = "Start and stop a tunnel session to populate server usage totals."
                        )
                    }
                } else {
                    items(state.usageServers.sortedByDescending { it.bytes }.take(10)) { srv ->
                        AceCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(srv.serverName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${srv.sessions} session(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    NetworkInspector.formatBytes(srv.bytes),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showWrap) {
        val monthName = SimpleDateFormat("MMMM yyyy", Locale.US).format(Date())
        val topServer = state.usageServers.maxByOrNull { it.bytes }?.serverName ?: "—"
        AlertDialog(
            onDismissRequest = { showWrap = false },
            title = { Text("$monthName Wrap") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Your monthly ACE Injector Pro summary:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Total traffic: ${NetworkInspector.formatBytes(monthBytes)}", style = MaterialTheme.typography.titleMedium)
                    Text("Sessions: ${state.usageDays.sumOf { it.sessions }}", style = MaterialTheme.typography.bodyMedium)
                    Text("Top server: $topServer", style = MaterialTheme.typography.bodyMedium)
                    Text("Connected time: ${NetworkInspector.formatDuration(state.usageDays.sumOf { it.durationMs })}", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                Button(onClick = { showWrap = false }) { Text("Done") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear usage history?") },
            text = { Text("This removes all saved daily traffic records and server totals from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearUsageHistory()
                        confirmClear = false
                    }
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun UsageBarChart(series: List<UsageDay>) {
    val maxBytes = (series.maxOfOrNull { it.totalBytes } ?: 0L).coerceAtLeast(1L)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
    ) {
        val baseY = size.height - 8f
        drawLine(
            color = AceChartBaseline,
            start = Offset(0f, baseY),
            end = Offset(size.width, baseY),
            strokeWidth = 2f
        )
        val count = series.size.coerceAtLeast(1)
        val slotW = size.width / count
        val barW = (slotW * 0.62f).coerceAtLeast(4f)
        series.forEachIndexed { idx, day ->
            val x = idx * slotW + (slotW - barW) / 2f
            val totalH = (day.totalBytes.toFloat() / maxBytes.toFloat()) * (baseY - 8f)
            if (totalH > 1f) {
                val upRatio = if (day.totalBytes > 0L) day.txBytes.toFloat() / day.totalBytes.toFloat() else 0f
                val upH = totalH * upRatio
                val downH = totalH - upH
                drawRoundRect(
                    color = AceChartDown,
                    topLeft = Offset(x, baseY - downH),
                    size = Size(barW, downH),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                if (upH > 1f) {
                    drawRoundRect(
                        color = AceChartUp,
                        topLeft = Offset(x, baseY - totalH),
                        size = Size(barW, upH),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    AceCard(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun NotificationsScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (state.notifications.isEmpty()) viewModel.refreshNotifications()
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "Notifications",
                subtitle = "${state.notifications.count { !it.isRead }} unread",
                onBack = onBack,
                trailing = {
                    Row {
                        IconButton(
                            onClick = { viewModel.refreshNotifications() },
                            modifier = Modifier.testTag("refresh_notifs_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                        }
                        IconButton(
                            onClick = { viewModel.markAllNotifsRead() },
                            modifier = Modifier.testTag("mark_all_read_button")
                        ) {
                            Icon(Icons.Filled.DoneAll, contentDescription = "Mark all read")
                        }
                        IconButton(
                            onClick = { viewModel.clearAllNotifs() },
                            modifier = Modifier.testTag("clear_all_notifs_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear all")
                        }
                    }
                }
            )

            if (state.notifsLoading && state.notifications.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (state.notifications.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    AceEmptyState(
                        icon = Icons.Filled.Notifications,
                        title = "You're all caught up",
                        body = if (state.supabaseConfigured) {
                            "No active announcements right now. Check back later."
                        } else {
                            "Connect Supabase credentials in Secrets to sync announcements."
                        },
                        action = {
                            OutlinedButton(onClick = { viewModel.refreshNotifications() }) {
                                Text("Refresh")
                            }
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        AceInlineBannerCard(
                            isPremium = state.account.isPremium,
                            adsInitialized = state.adState.initialized
                        )
                    }
                    items(state.notifications.sortedByDescending { it.createdAtMs }, key = { it.id }) { item ->
                        val typeColor = when (item.type.lowercase()) {
                            "account" -> AceTypeAccount
                            "promo" -> AceTypePromo
                            "alert" -> AceTypeAlert
                            "server" -> AceTypeServer
                            else -> AceTypeUpdate
                        }
                        AceCard(
                            onClick = {
                                viewModel.markNotifRead(item.id)
                                if (item.link.startsWith("https://")) {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
                                    }
                                }
                            },
                            modifier = Modifier.testTag("notification_card")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 5.dp)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(typeColor)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AceChip(label = item.type.uppercase(), color = typeColor)
                                        if (!item.isRead) {
                                            AceChip(label = "NEW", color = AceGold)
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.Bold
                                    )
                                    Text(
                                        item.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.hideNotif(item.id) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Dismiss notification")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
