package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.data.remote.RemoteConfig
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors

@Composable
fun MaintenanceNotice(
    maintenance: RemoteConfig.Maintenance,
    onDismiss: (() -> Unit)? = null
) {
    val ace = LocalAceColors.current
    val context = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    val container = if (ace.isDark) {
        ace.warning.copy(alpha = 0.16f)
    } else {
        ace.warning.copy(alpha = 0.12f)
    }
    val border = ace.warning.copy(alpha = if (ace.isDark) 0.55f else 0.40f)
    val title = maintenance.title.ifBlank { "Maintenance" }
    val message = maintenance.message.ifBlank { "ACE Injector is undergoing maintenance." }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(1.dp, border, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Build,
                contentDescription = "Maintenance",
                tint = ace.warning,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (onDismiss != null && !maintenance.blockConnect) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss maintenance notice",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 32.dp, top = 4.dp)
        )
        if (maintenance.blockConnect) {
            Text(
                text = "Connecting is paused until maintenance ends.",
                style = MaterialTheme.typography.labelMedium,
                color = ace.warning,
                modifier = Modifier.padding(start = 32.dp, top = 6.dp)
            )
        }
        if (maintenance.linkUrl.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, top = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(maintenance.linkUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                ) {
                    Text(maintenance.linkLabel.ifBlank { "Learn more" })
                }
            }
        }
    }
}
