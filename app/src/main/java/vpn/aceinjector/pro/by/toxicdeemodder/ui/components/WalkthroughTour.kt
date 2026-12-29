package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceOnGold
import kotlin.math.roundToInt

/**
 * Defines a single anchored step in the ID-to-ID walkthrough tour.
 */
data class WalkthroughStep(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val cornerRadius: Dp = 16.dp,
    val padding: Dp = 6.dp,
    val scrollableHomeTarget: Boolean = false
)

/**
 * Manages target bounds (keyed by string ID), active step index, and navigation
 * for the interactive spotlight walkthrough guide.
 */
@Stable
class WalkthroughController {
    private val _targets = mutableStateMapOf<String, Rect>()

    var steps: List<WalkthroughStep> by mutableStateOf(emptyList())
        private set

    var isActive: Boolean by mutableStateOf(false)
        private set

    var currentIndex: Int by mutableIntStateOf(0)
        private set

    val currentStep: WalkthroughStep?
        get() = if (isActive) steps.getOrNull(currentIndex) else null

    fun targetBounds(id: String): Rect? = _targets[id]

    fun registerTarget(id: String, boundsInRoot: Rect) {
        if (boundsInRoot.width > 0f && boundsInRoot.height > 0f) {
            _targets[id] = boundsInRoot
        }
    }

    fun start(newSteps: List<WalkthroughStep>) {
        if (newSteps.isEmpty()) return
        steps = newSteps
        currentIndex = 0
        isActive = true
    }

    /**
     * Advances to the next step. Returns true if the tour finished on the last step.
     */
    fun next(): Boolean {
        if (!isActive) return false
        return if (currentIndex + 1 < steps.size) {
            currentIndex++
            false
        } else {
            isActive = false
            true
        }
    }

    fun back() {
        if (isActive && currentIndex > 0) {
            currentIndex--
        }
    }

    fun dismiss() {
        isActive = false
    }
}

val LocalWalkthroughController = staticCompositionLocalOf<WalkthroughController?> { null }

@Composable
fun rememberWalkthroughController(): WalkthroughController = remember { WalkthroughController() }

/**
 * Registers this composable's bounds in root coordinates under [id] so the
 * spotlight walkthrough can glide cleanly from one control ID to the next.
 */
@Composable
fun Modifier.walkthroughTarget(id: String): Modifier {
    val controller = LocalWalkthroughController.current ?: return this
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            controller.registerTarget(id, coords.boundsInRoot())
        }
    }
}

/**
 * Default ID-to-ID walkthrough tour for ACE Injector Pro.
 * Free users get an extra step explaining session time and optional rewarded boosts.
 */
fun buildAceWalkthroughSteps(isPremium: Boolean): List<WalkthroughStep> = buildList {
    add(
        WalkthroughStep(
            id = "home_connect_button",
            title = "Connect Your Tunnel",
            description = "Tap Connect to start or stop the encrypted VPN tunnel. Your live status, timer, and upload/download speed appear right above.",
            icon = Icons.Filled.PowerSettingsNew,
            cornerRadius = 14.dp,
            padding = 6.dp,
            scrollableHomeTarget = true
        )
    )
    if (!isPremium) {
        add(
            WalkthroughStep(
                id = "home_boost_card",
                title = "Free Time & Quick Boost",
                description = "Check your remaining free session time here. Watch a short ad anytime to add ${vpn.aceinjector.pro.by.toxicdeemodder.util.DurationFormatter.plusMinutes(vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig.rewardMinutes())} of extra connection time.",
                icon = Icons.Filled.PlayArrow,
                cornerRadius = 16.dp,
                padding = 4.dp,
                scrollableHomeTarget = true
            )
        )
    }
    add(
        WalkthroughStep(
            id = "home_server_picker",
            title = "Servers & Offline Tweaks",
            description = "Browse ready-made servers and tweaks, favourite your best picks, or save tweaks for offline use anytime without internet.",
            icon = Icons.Filled.Public,
            cornerRadius = 16.dp,
            padding = 4.dp,
            scrollableHomeTarget = true
        )
    )
    add(
        WalkthroughStep(
            id = "home_tunnel_method",
            title = "Choose Tunnel Method",
            description = "Switch between SSH Direct, WebSocket, SSL/Stunnel, SNI, SlowDNS, Hysteria 2, UDPGW, and V2Ray/Xray.",
            icon = Icons.Filled.Language,
            cornerRadius = 16.dp,
            padding = 4.dp,
            scrollableHomeTarget = true
        )
    )
    add(
        WalkthroughStep(
            id = "home_logs",
            title = "Live Connection Logs",
            description = "Open real-time logs to verify handshakes, check latency, or troubleshoot why a tweak disconnected.",
            icon = Icons.Filled.Description,
            cornerRadius = 16.dp,
            padding = 4.dp,
            scrollableHomeTarget = true
        )
    )
    add(
        WalkthroughStep(
            id = "home_aspire",
            title = "ASPIRE AI Helper",
            description = "Need help with a host, payload, or error log? Chat with ASPIRE AI for formatted, step-by-step answers.",
            icon = Icons.Filled.AutoAwesome,
            cornerRadius = 16.dp,
            padding = 4.dp,
            scrollableHomeTarget = true
        )
    )
    add(
        WalkthroughStep(
            id = "home_tunnel_config",
            title = "Tunnel Configuration",
            description = "Edit your custom payload, remote proxy, or SNI host here. Locked configs stay safely masked so secrets remain private.",
            icon = Icons.Filled.Tune,
            cornerRadius = 16.dp,
            padding = 4.dp,
            scrollableHomeTarget = true
        )
    )
    add(
        WalkthroughStep(
            id = "nav_profiles",
            title = "V2Ray Profiles",
            description = "Import, edit, and switch between V2Ray/Xray links and saved profiles in one tap.",
            icon = Icons.Filled.Public,
            cornerRadius = 16.dp,
            padding = 4.dp
        )
    )
    add(
        WalkthroughStep(
            id = "nav_tools",
            title = "Tools & Data Usage",
            description = "Run Host Checker, inspect your Data Usage & Monthly Wrap, and view app notifications with date and time.",
            icon = Icons.Filled.Build,
            cornerRadius = 16.dp,
            padding = 4.dp
        )
    )
    add(
        WalkthroughStep(
            id = "nav_settings",
            title = "Settings & Replay Guide",
            description = "Set up SSH credentials, DNS/UDP forwarding, linked devices, and updates — or replay this walkthrough anytime in Settings.",
            icon = Icons.Filled.Settings,
            cornerRadius = 16.dp,
            padding = 4.dp
        )
    )
}

/**
 * Fullscreen interactive spotlight overlay that draws a crisp cutout window over
 * the active target ID and positions a directional tooltip card above or below it.
 */
@Composable
fun WalkthroughOverlay(
    controller: WalkthroughController,
    onComplete: () -> Unit,
    onSkip: () -> Unit
) {
    val step = controller.currentStep
    AnimatedVisibility(
        visible = controller.isActive && step != null,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(180))
    ) {
        val activeStep = step ?: return@AnimatedVisibility
        val density = LocalDensity.current
        var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
        var cardHeightPx by remember { mutableIntStateOf(0) }

        BackHandler(enabled = controller.isActive) {
            if (controller.currentIndex > 0) {
                controller.back()
            } else {
                controller.dismiss()
                onSkip()
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        overlayOrigin = coords.boundsInRoot().topLeft
                    }
                }
                .pointerInput(Unit) {
                    // Absorb background taps so users follow the guided tour cleanly.
                    detectTapGestures { /* no-op */ }
                }
                .testTag("walkthrough_overlay")
        ) {
            val containerWidthPx = with(density) { maxWidth.toPx() }
            val containerHeightPx = with(density) { maxHeight.toPx() }
            val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
            val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
            val padPx = with(density) { activeStep.padding.toPx() }
            val cornerPx = with(density) { activeStep.cornerRadius.toPx() }
            val marginPx = with(density) { 16.dp.toPx() }
            val gapPx = with(density) { 14.dp.toPx() }
            val arrowSizePx = with(density) { 10.dp.toPx() }

            val rawTarget = controller.targetBounds(activeStep.id)
            val localTarget = rawTarget?.let { r ->
                Rect(
                    left = (r.left - overlayOrigin.x - padPx).coerceAtLeast(4f),
                    top = (r.top - overlayOrigin.y - padPx).coerceAtLeast(4f),
                    right = (r.right - overlayOrigin.x + padPx).coerceAtMost(containerWidthPx - 4f),
                    bottom = (r.bottom - overlayOrigin.y + padPx).coerceAtMost(containerHeightPx - 4f)
                )
            }

            val hasSpotlight = localTarget != null && localTarget.width > 8f && localTarget.height > 8f
            val targetRectForAnim = localTarget ?: Rect(
                left = containerWidthPx / 2f,
                top = containerHeightPx / 2f,
                right = containerWidthPx / 2f,
                bottom = containerHeightPx / 2f
            )

            val animRect by animateRectAsState(
                targetValue = targetRectForAnim,
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "spotlight_rect"
            )

            val pulseTransition = rememberInfiniteTransition(label = "spotlight_pulse")
            val pulseAlpha by pulseTransition.animateFloat(
                initialValue = 0.55f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "spotlight_alpha"
            )
            val pulseExpand by pulseTransition.animateFloat(
                initialValue = 0f,
                targetValue = with(density) { 4.dp.toPx() },
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "spotlight_expand"
            )

            val scrimColor = Color.Black.copy(alpha = 0.74f)
            val ringColor = AceGold
            val cardBgColor = MaterialTheme.colorScheme.surface

            // Scrim with true transparent cutout + glowing accent ring
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            ) {
                drawRect(color = scrimColor)
                if (hasSpotlight && animRect.width > 2f && animRect.height > 2f) {
                    val rr = CornerRadius(cornerPx, cornerPx)
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(animRect.left, animRect.top),
                        size = Size(animRect.width, animRect.height),
                        cornerRadius = rr,
                        blendMode = BlendMode.Clear
                    )
                    // Crisp inner border
                    drawRoundRect(
                        color = ringColor,
                        topLeft = Offset(animRect.left, animRect.top),
                        size = Size(animRect.width, animRect.height),
                        cornerRadius = rr,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                    // Subtle animated outer halo
                    drawRoundRect(
                        color = ringColor.copy(alpha = 0.35f * pulseAlpha),
                        topLeft = Offset(animRect.left - pulseExpand, animRect.top - pulseExpand),
                        size = Size(animRect.width + pulseExpand * 2f, animRect.height + pulseExpand * 2f),
                        cornerRadius = CornerRadius(cornerPx + pulseExpand, cornerPx + pulseExpand),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // Determine tooltip vertical placement (above vs below spotlight)
            val estimatedCardH = if (cardHeightPx > 0) cardHeightPx.toFloat() else with(density) { 210.dp.toPx() }
            val spaceBelow = if (hasSpotlight) containerHeightPx - navBarBottomPx - marginPx - (localTarget!!.bottom + gapPx) else 0f
            val spaceAbove = if (hasSpotlight) (localTarget!!.top - gapPx) - (statusBarTopPx + marginPx) else 0f
            val placeBelow = hasSpotlight && (spaceBelow >= estimatedCardH || spaceBelow >= spaceAbove)

            val cardTopPx = when {
                !hasSpotlight -> ((containerHeightPx - estimatedCardH) / 2f)
                    .coerceIn(statusBarTopPx + marginPx, (containerHeightPx - navBarBottomPx - estimatedCardH - marginPx).coerceAtLeast(statusBarTopPx + marginPx))
                placeBelow -> (localTarget!!.bottom + gapPx + arrowSizePx)
                    .coerceAtMost((containerHeightPx - navBarBottomPx - estimatedCardH - marginPx).coerceAtLeast(statusBarTopPx + marginPx))
                else -> (localTarget!!.top - gapPx - arrowSizePx - estimatedCardH)
                    .coerceAtLeast(statusBarTopPx + marginPx)
            }

            // Directional pointer arrow aligned to target center X
            if (hasSpotlight) {
                val targetCenterX = localTarget!!.center.x.coerceIn(
                    marginPx + with(density) { 24.dp.toPx() },
                    containerWidthPx - marginPx - with(density) { 24.dp.toPx() }
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val path = Path()
                    if (placeBelow) {
                        val baseY = cardTopPx + 1f
                        path.moveTo(targetCenterX, baseY - arrowSizePx)
                        path.lineTo(targetCenterX - arrowSizePx, baseY)
                        path.lineTo(targetCenterX + arrowSizePx, baseY)
                        path.close()
                    } else {
                        val baseY = cardTopPx + estimatedCardH - 1f
                        path.moveTo(targetCenterX, baseY + arrowSizePx)
                        path.lineTo(targetCenterX - arrowSizePx, baseY)
                        path.lineTo(targetCenterX + arrowSizePx, baseY)
                        path.close()
                    }
                    drawPath(path = path, color = cardBgColor)
                }
            }

            // Coach-mark tooltip card
            val totalSteps = controller.steps.size
            val isFirst = controller.currentIndex == 0
            val isLast = controller.currentIndex == totalSteps - 1

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, cardTopPx.roundToInt()) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .border(1.dp, AceGold.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .onSizeChanged { cardHeightPx = it.height }
                        .testTag("walkthrough_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Top bar: Icon + Step badge + Skip button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AceGold.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = activeStep.icon,
                                    contentDescription = null,
                                    tint = AceGold,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "STEP ${controller.currentIndex + 1} OF $totalSteps",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    controller.dismiss()
                                    onSkip()
                                },
                                modifier = Modifier.testTag("walkthrough_skip_button")
                            ) {
                                Text("Skip", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        // Step copy animated cleanly left/right
                        AnimatedContent(
                            targetState = activeStep,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { it / 6 })
                                    .togetherWith(fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { -it / 6 })
                            },
                            label = "walkthrough_copy"
                        ) { s ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = s.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = s.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Dot progress indicators
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(totalSteps) { idx ->
                                val active = idx == controller.currentIndex
                                val passed = idx < controller.currentIndex
                                Box(
                                    modifier = Modifier
                                        .height(6.dp)
                                        .width(if (active) 20.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                active -> AceGold
                                                passed -> AceGold.copy(alpha = 0.5f)
                                                else -> MaterialTheme.colorScheme.outlineVariant
                                            }
                                        )
                                )
                            }
                        }

                        // Footer navigation controls (48dp touch targets)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isFirst) {
                                TextButton(
                                    onClick = { controller.back() },
                                    modifier = Modifier.testTag("walkthrough_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Back")
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }

                            Button(
                                onClick = {
                                    val finished = controller.next()
                                    if (finished) onComplete()
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AceGold,
                                    contentColor = AceOnGold
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("walkthrough_next_button")
                            ) {
                                Text(
                                    text = if (isLast) "Finish" else "Next",
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (isLast) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
