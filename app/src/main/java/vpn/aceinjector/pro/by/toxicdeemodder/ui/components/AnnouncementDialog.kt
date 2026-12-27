package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.Announcement
import java.util.concurrent.TimeUnit

private val announcementHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
}

private suspend fun fetchAnnouncementBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val req = Request.Builder().url(url).build()
        announcementHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bytes = resp.body?.bytes() ?: return@use null
            if (bytes.size > 6 * 1024 * 1024) return@use null // 6 MB safety cap
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 720) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
    }.getOrNull()
}

@Composable
fun AnnouncementDialog(
    announcement: Announcement,
    onOk: () -> Unit,
    onVisit: (String) -> Unit,
    onClose: () -> Unit
) {
    var bannerBitmap by remember(announcement.imageUrl) { mutableStateOf<Bitmap?>(null) }
    var imageLoading by remember(announcement.imageUrl) { mutableStateOf(announcement.hasValidImageUrl) }

    LaunchedEffect(announcement.imageUrl) {
        if (announcement.hasValidImageUrl) {
            imageLoading = true
            bannerBitmap = fetchAnnouncementBitmap(announcement.imageUrl)
            imageLoading = false
        } else {
            bannerBitmap = null
            imageLoading = false
        }
    }

    Dialog(
        onDismissRequest = { if (announcement.dismissible) onClose() },
        properties = DialogProperties(
            dismissOnBackPress = announcement.dismissible,
            dismissOnClickOutside = announcement.dismissible,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 420.dp)
                .testTag("announcement_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header banner: image if loaded/loading, else sleek themed gradient strip
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (bannerBitmap != null) {
                        Image(
                            bitmap = bannerBitmap!!.asImageBitmap(),
                            contentDescription = announcement.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                        // Subtle top scrim so badge and close icon stay crisp on bright photos
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                                    )
                                )
                        )
                    } else if (imageLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                                        )
                                    )
                                )
                        )
                    }

                    // Top bar overlay: badge pill + optional close icon
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (bannerBitmap != null) {
                                Color.Black.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Campaign,
                                    contentDescription = null,
                                    tint = if (bannerBitmap != null) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = announcement.badge.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (bannerBitmap != null) Color.White else MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (announcement.showClose) {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.testTag("announcement_close_icon")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (bannerBitmap != null) Color.Black.copy(alpha = 0.5f)
                                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Close announcement",
                                        tint = if (bannerBitmap != null) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Content body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = announcement.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (announcement.body.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = announcement.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Dynamic button bar based on announcement placeholders
                    val hasVisit = announcement.hasValidVisitUrl
                    val showOk = announcement.showOk
                    val showClose = announcement.showClose

                    when {
                        hasVisit && showOk -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onOk,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("announcement_ok_button")
                                ) {
                                    Text(announcement.okLabel, maxLines = 1)
                                }
                                Button(
                                    onClick = { onVisit(announcement.visitUrl) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("announcement_visit_button")
                                ) {
                                    Text(announcement.visitLabel, maxLines = 1)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        hasVisit -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (showClose) {
                                    TextButton(
                                        onClick = onClose,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("announcement_close_button")
                                    ) {
                                        Text("Close")
                                    }
                                }
                                Button(
                                    onClick = { onVisit(announcement.visitUrl) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("announcement_visit_button")
                                ) {
                                    Text(announcement.visitLabel, maxLines = 1)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        showOk -> {
                            Button(
                                onClick = onOk,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("announcement_ok_button")
                            ) {
                                Text(announcement.okLabel)
                            }
                        }

                        showClose -> {
                            OutlinedButton(
                                onClick = onClose,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("announcement_close_button")
                            ) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }
}
