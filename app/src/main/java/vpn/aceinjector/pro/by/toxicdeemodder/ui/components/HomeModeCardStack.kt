package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.NetworkInspector
import vpn.aceinjector.pro.by.toxicdeemodder.data.gaming.GamingProbeStats
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectionState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGreen
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import kotlin.math.roundToInt

@Composable
fun HomeModeCardStack(
    gamingEnabled: Boolean,
    gamingSelected: Boolean,
    onSelectGaming: () -> Unit,
    onSelectVpn: () -> Unit,
    vpnCard: @Composable () -> Unit,
    gamingCard: @Composable () -> Unit
) {
    if (!gamingEnabled) {
        vpnCard()
        return
    }
    val context = LocalContext.current
    val reducedMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val flickPx = with(density) { 88.dp.toPx() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .pointerInput(gamingSelected, reducedMotion) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val shouldFlip = kotlin.math.abs(offsetX.value) > flickPx
                            scope.launch {
                                if (shouldFlip) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (!reducedMotion) {
                                        offsetX.animateTo(
                                            if (offsetX.value > 0) 900f else -900f,
                                            spring(stiffness = Spring.StiffnessMediumLow)
                                        )
                                    }
                                    if (gamingSelected) onSelectVpn() else onSelectGaming()
                                    offsetX.snapTo(0f)
                                } else if (reducedMotion) {
                                    offsetX.snapTo(0f)
                                } else {
                                    offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMedium))
                                }
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, start = 10.dp, end = 4.dp)
                    .scale(if (reducedMotion) 1f else 0.96f)
                    .rotate(if (reducedMotion) 0f else if (gamingSelected) -2.2f else 2.2f)
            ) {
                if (gamingSelected) vpnCard() else gamingCard()
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .fillMaxWidth()
            ) {
                if (gamingSelected) gamingCard() else vpnCard()
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeDot(label = "VPN", selected = !gamingSelected)
            Spacer(Modifier.width(10.dp))
            ModeDot(label = "GAMING", selected = gamingSelected)
        }
    }
}

@Composable
private fun ModeDot(label: String, selected: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(if (selected) 8.dp else 6.dp)
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
fun GamingHeroCard(
    connectionState: ConnectionState,
    serverName: String,
    stats: GamingProbeStats,
    downSpeedBps: Long,
    upSpeedBps: Long,
    connectBlockedMessage: String?,
    onConnectToggle: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF07140F), Color(0xFF10261C), Color(0xFF1A0B14))
                )
            )
            .padding(20.dp)
            .testTag("gaming_mode_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SportsEsports, contentDescription = "Gaming Mode", tint = AceGreen, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("GAMING MODE", color = AceGreen, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                text = stats.quality,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = serverName.ifBlank { "Pick an SSH Direct server" },
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = connectionState.label,
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF9BE7C4)
        )
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GamingStat("Ping", stats.pingMs?.let { "$it ms" } ?: "—")
            GamingStat("Jitter", stats.jitterMs?.let { "$it ms" } ?: "—")
            GamingStat("Loss", "${stats.packetLossPercent}%")
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GamingStat("Down", "${NetworkInspector.formatBytes(downSpeedBps)}/s")
            GamingStat("Up", "${NetworkInspector.formatBytes(upSpeedBps)}/s")
        }
        Spacer(Modifier.height(16.dp))
        if (!connectBlockedMessage.isNullOrBlank() && !connectionState.isActive) {
            Text(connectBlockedMessage, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        } else {
            Button(
                onClick = onConnectToggle,
                colors = ButtonDefaults.buttonColors(containerColor = AceGreen, contentColor = AceOnGold),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("gaming_connect_button")
            ) {
                Text(
                    text = if (connectionState.isActive) "DISCONNECT" else "CONNECT",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun GamingStat(label: String, value: String) {
    Column {
        Text(label, color = Color(0xFF9BE7C4), style = MaterialTheme.typography.labelSmall)
        Text(value, color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}
