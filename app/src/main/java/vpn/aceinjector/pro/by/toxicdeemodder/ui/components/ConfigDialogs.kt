package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold

data class ExportConfigOptions(
    val name: String,
    val method: TunnelMethod,
    val locked: Boolean,
    val password: String,
    val expiresAtMs: Long,
    val message: String
)

@Composable
fun ExportConfigDialog(
    initialName: String,
    initialMethod: TunnelMethod,
    initialMessage: String,
    onDismiss: () -> Unit,
    onExport: (ExportConfigOptions) -> Unit
) {
    var name by remember { mutableStateOf(initialName.ifBlank { initialMethod.shortLabel }) }
    var method by remember { mutableStateOf(initialMethod) }
    var locked by remember { mutableStateOf(true) }
    var usePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var expiryDays by remember { mutableIntStateOf(7) } // 0 = never
    var message by remember { mutableStateOf(initialMessage) }

    val dayPresets = listOf(0 to "Never", 1 to "1d", 3 to "3d", 7 to "7d", 14 to "14d", 30 to "30d")

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = AceGold) },
        title = { Text("Export .acei Config") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Exported files are encrypted with AES-256-GCM (ACEI2) and tagged with this app version.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Config name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("export_name_input")
                )

                Text("Tunnel method", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TunnelMethod.entries.forEach { m ->
                        FilterChip(
                            selected = method == m,
                            onClick = { method = m },
                            label = { Text(m.shortLabel) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lock config details", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Hide host, SSH, SNI, payload & logs on import",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = locked, onCheckedChange = { locked = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Password protect", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Require a password before importing",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = usePassword, onCheckedChange = { usePassword = it })
                }

                if (usePassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Config password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("export_password_input")
                    )
                }

                Text("Expiry date", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dayPresets.forEach { (days, label) ->
                        FilterChip(
                            selected = expiryDays == days,
                            onClick = { expiryDays = days },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = message,
                    onValueChange = { message = vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(it) },
                    label = { Text("Config message / HTML (optional)") },
                    placeholder = { Text("Plain text or HTML: <b>Credits</b>, <br>, <a href=\"https://...\">Link</a>") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("export_message_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val expiresAt = if (expiryDays > 0) {
                        System.currentTimeMillis() + expiryDays.toLong() * 86_400_000L
                    } else 0L
                    onExport(
                        ExportConfigOptions(
                            name = name.trim().ifBlank { method.shortLabel },
                            method = method,
                            locked = locked,
                            password = if (usePassword) password else "",
                            expiresAtMs = expiresAt,
                            message = vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits.cap(message.trim())
                        )
                    )
                },
                enabled = !usePassword || password.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("export_confirm_button")
            ) {
                Text("Export .acei")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ImportPasswordDialog(
    errorText: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Key, contentDescription = null, tint = AceGold) },
        title = { Text("Password Required") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enter the password to unlock and import this .acei configuration.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = !errorText.isNullOrBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("import_password_input")
                )
                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(password) },
                enabled = password.isNotEmpty(),
                modifier = Modifier.testTag("import_password_confirm")
            ) { Text("Unlock & Import") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ConfigMessageDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title.ifBlank { "Config Message" }) },
        text = {
            ConfigNoteText(
                note = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fadeColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.testTag("config_message_ok")) {
                Text("OK")
            }
        }
    )
}

@Composable
fun SshCredentialsRequiredDialog(
    methodTitle: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("SSH Credentials Required") },
        text = {
            Column {
                Text(
                    "$methodTitle requires SSH server credentials before connecting.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Please enter your SSH host, port, username, and password in SSH Credentials.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings, modifier = Modifier.testTag("ssh_alert_setup_button")) {
                Text("Set Up SSH")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Later") }
        }
    )
}
