package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vpn.aceinjector.pro.by.toxicdeemodder.BuildConfig
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceBlue
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import kotlinx.coroutines.delay

@Composable
fun AceSplashScreen(
    onFinished: () -> Unit
) {
    var progressTarget by remember { mutableFloatStateOf(0.18f) }
    var statusText by remember { mutableStateOf("Starting secure engine…") }
    var visible by remember { mutableStateOf(false) }

    val progress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "splash_progress"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "splash_alpha"
    )

    val pulseTransition = rememberInfiniteTransition(label = "splash_pulse")
    val outerScale by pulseTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outer_scale"
    )
    val outerAlpha by pulseTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.10f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "outer_alpha"
    )

    LaunchedEffect(Unit) {
        visible = true
        delay(450L)
        progressTarget = 0.56f
        statusText = "Checking configuration & updates…"
        delay(550L)
        progressTarget = 0.92f
        statusText = "Preparing tunnel workspace…"
        delay(450L)
        progressTarget = 1f
        statusText = "Ready"
        delay(200L)
        onFinished()
    }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0B1220),
            Color(0xFF10203A),
            Color(0xFF090F1C)
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .padding(horizontal = 32.dp)
                .alpha(contentAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Animated emblem
            Box(
                modifier = Modifier.size(140.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .scale(outerScale)
                        .alpha(outerAlpha)
                        .clip(CircleShape)
                        .border(2.dp, AceBlue, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    AceBlue.copy(alpha = 0.28f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF1D4ED8), Color(0xFF0EA5E9))
                            )
                        )
                        .border(1.5.dp, AceGold.copy(alpha = 0.7f), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "ACE Injector Pro",
                        tint = Color.White,
                        modifier = Modifier.size(46.dp)
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            Text(
                text = "ACE Injector Pro",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 0.4.sp
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Fast • Secure • Unrestricted",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF93C5FD),
                letterSpacing = 0.8.sp
            )

            Spacer(Modifier.height(36.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(8.dp)),
                color = AceGold,
                trackColor = Color.White.copy(alpha = 0.14f)
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.78f)
            )
        }

        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.42f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 28.dp)
        )
    }
}
