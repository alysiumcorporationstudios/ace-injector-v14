package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.R
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.SecurityChecker
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceFeatureIcon
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceHeroCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceHeroSub
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors

@Composable
fun OnboardingScreen(
    onGoogleSignIn: () -> Unit,
    onContinueGuest: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var step by remember { mutableIntStateOf(1) }
    val securityItems = remember(step) { if (step == 3) SecurityChecker.runChecks(context) else emptyList() }
    val checkNotifPermission = {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
    var notifGranted by remember { mutableStateOf(checkNotifPermission()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = checkNotifPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted || checkNotifPermission()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "SECURE VPN • STEP $step OF 3",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { idx ->
                Box(
                    modifier = Modifier
                        .height(4.dp)
                        .weight(1f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (idx < step) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline
                        )
                )
            }
        }

        AnimatedContent(targetState = step, label = "onboarding_step") { current ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (current) {
                    1 -> {
                        AceHeroCard {
                            Image(
                                painter = painterResource(R.drawable.ace_injector_icon),
                                contentDescription = "ACE Injector",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "Welcome to ACE Injector Pro",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Fast connections with clear choices, privacy controls, and a plan that works for you.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AceHeroSub
                            )
                        }
                        PillarCard(
                            icon = Icons.Filled.Lock,
                            title = "Private by design",
                            body = "Your VPN settings and V2Ray profiles stay encrypted on your device."
                        )
                        PillarCard(
                            icon = Icons.Filled.Shield,
                            title = "Transparent access",
                            body = "Use the free plan as a guest or sign in with Google to sync and redeem premium access."
                        )
                        PillarCard(
                            icon = Icons.Filled.Security,
                            title = "Protected sessions",
                            body = "We check the device environment before enabling security-sensitive features."
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { step = 2 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("onboarding_next_1"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Review permissions", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    2 -> {
                        AceHeroCard {
                            Text(
                                text = "Privacy first",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Choose what you share. ACE Injector Pro does not require an account for basic guest use.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AceHeroSub
                            )
                        }
                        PillarCard(
                            icon = Icons.Filled.Notifications,
                            title = "Notifications",
                            body = "Allow notifications so connection status, timer warnings, and server alerts reach you.",
                            actionLabel = if (Build.VERSION.SDK_INT >= 33) {
                                if (notifGranted) "Allowed" else "Allow"
                            } else null,
                            actionEnabled = !notifGranted,
                            onAction = {
                                if (Build.VERSION.SDK_INT >= 33 && !notifGranted) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                        )
                        PillarCard(
                            icon = Icons.Filled.FolderOpen,
                            title = "Zero-permission file import",
                            body = "Importing and exporting config files uses Android's system document picker — no broad storage permission needed."
                        )
                        PillarCard(
                            icon = Icons.Filled.Analytics,
                            title = "Anonymous stats",
                            body = "Anonymous usage stats are on by default. You can turn them off anytime in Settings."
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { step = 1 },
                                modifier = Modifier.height(52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Back")
                            }
                            Button(
                                onClick = { step = 3 },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("onboarding_next_2"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Continue to security", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    else -> {
                        val ace = LocalAceColors.current
                        AceHeroCard {
                            Text(
                                text = "Security check",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Live report of this device environment.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AceHeroSub
                            )
                        }
                        securityItems.forEach { item ->
                            AceCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (item.passed) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                        contentDescription = if (item.passed) "Passed" else "Warning",
                                        tint = if (item.passed) ace.success else ace.warning,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            item.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = onGoogleSignIn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("onboarding_google_signin"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Sign in with Google", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onContinueGuest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("onboarding_guest_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onBackground)
                        ) {
                            Text("Continue as guest")
                        }
                        Text(
                            text = "By continuing, you accept the ACE Injector Pro terms and privacy notice.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PillarCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null
) {
    AceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AceFeatureIcon(icon = icon, tint = AceGold)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onAction,
                    enabled = actionEnabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("onboarding_notif_permission_button")
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
