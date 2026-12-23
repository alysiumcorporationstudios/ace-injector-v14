package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.data.core.V2RayLinkParser
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.V2RayProfile
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceChip
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceEmptyState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceBlue
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AceGold
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.AcePurple
import vpn.aceinjector.pro.by.toxicdeemodder.ui.theme.LocalAceColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun V2RayProfilesScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onEditProfile: (String?) -> Unit,
    onBack: (() -> Unit)? = null
) {
    val ace = LocalAceColors.current
    val clipboard = LocalClipboardManager.current
    var showImportDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<V2RayProfile?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onEditProfile(null) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_v2ray_profile_fab")
            ) {
                Icon(Icons.Filled.Add, contentDescription = "New V2Ray profile")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = "V2Ray Profiles",
                subtitle = "${state.v2rayProfiles.size} encrypted in keystore vault",
                onBack = onBack,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                val text = clipboard.getText()?.text.orEmpty()
                                if (text.isBlank()) {
                                    viewModel.emitToast("Clipboard is empty")
                                } else {
                                    viewModel.emitToast(viewModel.importV2RayText(text))
                                }
                            },
                            modifier = Modifier.testTag("paste_v2ray_button")
                        ) {
                            Icon(
                                Icons.Filled.ContentPaste,
                                contentDescription = "Import from clipboard",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = { showImportDialog = true },
                            modifier = Modifier.testTag("import_v2ray_dialog_button")
                        ) {
                            Icon(
                                Icons.Filled.QrCode2,
                                contentDescription = "Paste link or subscription",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    AceInlineBannerCard(
                        isPremium = state.account.isPremium,
                        adsInitialized = state.adState.initialized
                    )
                }
                if (state.v2rayProfiles.isEmpty()) {
                    item {
                        AceEmptyState(
                            icon = Icons.Filled.Public,
                            title = "No V2Ray profiles yet",
                            body = "Import a trojan://, vless://, vmess://, or ss:// share link, paste a subscription list, or create a profile manually.",
                            action = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { showImportDialog = true },
                                        modifier = Modifier.testTag("empty_import_v2ray_button")
                                    ) {
                                        Text("Import link")
                                    }
                                    OutlinedButton(
                                        onClick = { onEditProfile(null) },
                                        modifier = Modifier.testTag("empty_create_v2ray_button")
                                    ) {
                                        Text("Create")
                                    }
                                }
                            }
                        )
                    }
                } else {
                    items(state.v2rayProfiles, key = { it.id }) { profile ->
                        val isActive = state.settings.activeV2RayId == profile.id
                        val protoColor = when (profile.protocol.lowercase()) {
                            V2RayProfile.PROTOCOL_VLESS -> AceBlue
                            V2RayProfile.PROTOCOL_VMESS -> AcePurple
                            V2RayProfile.PROTOCOL_SHADOWSOCKS -> AceGold
                            else -> MaterialTheme.colorScheme.primary
                        }
                        AceCard(
                            onClick = { viewModel.selectV2RayProfile(profile) },
                            modifier = Modifier.testTag("v2ray_profile_card")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AceChip(label = profile.badge, color = protoColor)
                                        if (profile.locked) {
                                            AceChip(label = "LOCKED", color = ace.warning)
                                        }
                                        if (profile.isExpired) {
                                            AceChip(label = "EXPIRED", color = ace.danger)
                                        }
                                        if (isActive) {
                                            AceChip(label = "ACTIVE", color = ace.success)
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = profile.name.ifBlank { "${profile.badge} Profile" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = profile.displaySummary(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (profile.expiresAt > 0L) {
                                        val expText = remember(profile.expiresAt) {
                                            SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(profile.expiresAt))
                                        }
                                        Text(
                                            text = "Expires: $expText",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (profile.isExpired) ace.danger else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isActive) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Active profile",
                                        tint = ace.success,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!profile.locked) {
                                    IconButton(
                                        onClick = {
                                            val link = runCatching { V2RayLinkParser.export(profile) }.getOrDefault("")
                                            if (link.isNotBlank()) {
                                                clipboard.setText(AnnotatedString(link))
                                                viewModel.emitToast("Share link copied")
                                            } else {
                                                viewModel.emitToast("Could not export link")
                                            }
                                        },
                                        modifier = Modifier.testTag("export_v2ray_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.Share,
                                            contentDescription = "Copy share link",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { onEditProfile(profile.id) },
                                        modifier = Modifier.testTag("edit_v2ray_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.Edit,
                                            contentDescription = "Edit profile",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(end = 8.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Lock,
                                            contentDescription = "Locked",
                                            tint = ace.warning,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            "Protected",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = ace.warning
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { deleteTarget = profile },
                                    modifier = Modifier.testTag("delete_v2ray_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete profile",
                                        tint = ace.danger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        var raw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import share link / subscription") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste trojan://, vless://, vmess://, ss:// links, a base64 subscription, or raw Xray / .acei JSON.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = raw,
                        onValueChange = { raw = it },
                        label = { Text("Links or Base64") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_v2ray_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.emitToast(viewModel.importV2RayText(raw))
                        showImportDialog = false
                    },
                    modifier = Modifier.testTag("confirm_import_v2ray_button")
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete profile?") },
            text = { Text("Remove \"${target.name.ifBlank { target.badge }}\" from your device vault?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteV2RayProfile(target.id)
                        deleteTarget = null
                    },
                    modifier = Modifier.testTag("confirm_delete_v2ray_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun V2RayEditorScreen(
    profileId: String?,
    state: AceUiState,
    viewModel: AceViewModel,
    onBack: () -> Unit
) {
    val existing = remember(profileId, state.v2rayProfiles) {
        state.v2rayProfiles.find { it.id == profileId }
    }
    if (existing?.locked == true) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
            Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                AceScreenHeader(
                    title = "Protected Profile",
                    subtitle = "Details hidden",
                    onBack = onBack
                )
                AceCard(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "This V2Ray profile is locked. Host, credentials, transport, and Xray JSON are hidden and cannot be edited or exported.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }
    var tabIndex by remember { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current

    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var protocol by remember(existing) { mutableStateOf(existing?.protocol ?: V2RayProfile.PROTOCOL_VLESS) }
    var address by remember(existing) { mutableStateOf(existing?.address.orEmpty()) }
    var port by remember(existing) { mutableStateOf((existing?.port ?: 443).toString()) }
    var secret by remember(existing) { mutableStateOf(existing?.secret.orEmpty()) }
    var network by remember(existing) { mutableStateOf(existing?.network ?: "ws") }
    var security by remember(existing) { mutableStateOf(existing?.security ?: "tls") }
    var sni by remember(existing) { mutableStateOf(existing?.sni.orEmpty()) }
    var wsPath by remember(existing) { mutableStateOf(existing?.wsPath.orEmpty()) }
    var wsHost by remember(existing) { mutableStateOf(existing?.wsHost.orEmpty()) }
    var xhttpMode by remember(existing) { mutableStateOf(existing?.xhttpMode.orEmpty()) }
    var xhttpExtra by remember(existing) { mutableStateOf(existing?.xhttpExtra.orEmpty()) }
    var grpcService by remember(existing) { mutableStateOf(existing?.grpcService.orEmpty()) }
    var flow by remember(existing) { mutableStateOf(existing?.flow.orEmpty()) }
    var encryption by remember(existing) { mutableStateOf(existing?.encryption.orEmpty()) }
    var pbk by remember(existing) { mutableStateOf(existing?.pbk.orEmpty()) }
    var sid by remember(existing) { mutableStateOf(existing?.sid.orEmpty()) }
    var fingerprint by remember(existing) { mutableStateOf(existing?.fingerprint.orEmpty()) }
    var allowInsecure by remember(existing) { mutableStateOf(existing?.allowInsecure ?: false) }
    var muxEnabled by remember(existing) { mutableStateOf(existing?.muxEnabled ?: false) }
    var sniffingEnabled by remember(existing) { mutableStateOf(existing?.sniffingEnabled ?: false) }
    var bypassLan by remember(existing) { mutableStateOf(existing?.bypassLan ?: true) }
    var dnsServers by remember(existing) { mutableStateOf(existing?.dnsServers.orEmpty()) }
    var jsonText by remember(existing) { mutableStateOf(existing?.configJson.orEmpty()) }

    fun buildCurrentProfile(): V2RayProfile = V2RayProfile(
        id = existing?.id ?: java.util.UUID.randomUUID().toString(),
        name = name.trim(),
        protocol = protocol,
        address = address.trim(),
        port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 443,
        secret = secret.trim(),
        network = network,
        wsPath = wsPath.trim(),
        wsHost = wsHost.trim(),
        xhttpMode = xhttpMode.trim(),
        xhttpExtra = xhttpExtra.trim(),
        grpcService = grpcService.trim(),
        security = security,
        sni = sni.trim(),
        allowInsecure = allowInsecure,
        fingerprint = fingerprint.trim(),
        pbk = pbk.trim(),
        sid = sid.trim(),
        encryption = encryption.trim(),
        flow = flow.trim(),
        muxEnabled = muxEnabled,
        sniffingEnabled = sniffingEnabled,
        dnsServers = dnsServers.trim(),
        bypassLan = bypassLan,
        configJson = if (tabIndex == 1 && jsonText.isNotBlank()) jsonText else "",
        createdAt = existing?.createdAt ?: System.currentTimeMillis()
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AceScreenHeader(
                title = if (existing == null) "New V2Ray Profile" else "Edit Profile",
                subtitle = protocol.uppercase(),
                onBack = onBack,
                trailing = {
                    Button(
                        onClick = {
                            if (address.isBlank() && tabIndex == 0) {
                                viewModel.emitToast("Server address is required")
                                return@Button
                            }
                            viewModel.saveV2RayProfile(buildCurrentProfile())
                            onBack()
                        },
                        modifier = Modifier.testTag("save_v2ray_profile_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save")
                    }
                }
            )

            TabRow(selectedTabIndex = tabIndex) {
                Tab(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    text = { Text("Form") },
                    modifier = Modifier.testTag("v2ray_tab_form")
                )
                Tab(
                    selected = tabIndex == 1,
                    onClick = {
                        jsonText = V2RayLinkParser.buildConfigJson(buildCurrentProfile())
                        tabIndex = 1
                    },
                    text = { Text("Xray JSON") },
                    modifier = Modifier.testTag("v2ray_tab_json")
                )
            }

            if (tabIndex == 0) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Profile name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("v2ray_name_input")
                    )

                    Text("Protocol", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            V2RayProfile.PROTOCOL_TROJAN to "Trojan",
                            V2RayProfile.PROTOCOL_VLESS to "VLESS",
                            V2RayProfile.PROTOCOL_VMESS to "VMess",
                            V2RayProfile.PROTOCOL_SHADOWSOCKS to "Shadowsocks"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = protocol == key,
                                onClick = { protocol = key },
                                label = { Text(label) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Address / host") },
                            singleLine = true,
                            modifier = Modifier.weight(2f).testTag("v2ray_address_input")
                        )
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter(Char::isDigit).take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag("v2ray_port_input")
                        )
                    }

                    OutlinedTextField(
                        value = secret,
                        onValueChange = { secret = it },
                        label = {
                            Text(if (protocol == V2RayProfile.PROTOCOL_TROJAN || protocol == V2RayProfile.PROTOCOL_SHADOWSOCKS) "Password" else "UUID")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("v2ray_secret_input")
                    )

                    if (protocol == V2RayProfile.PROTOCOL_SHADOWSOCKS) {
                        OutlinedTextField(
                            value = encryption,
                            onValueChange = { encryption = it },
                            label = { Text("Cipher (e.g. aes-256-gcm)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text("Transport", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("tcp", "ws", "httpupgrade", "xhttp", "grpc").forEach { key ->
                            FilterChip(
                                selected = network == key,
                                onClick = { network = key },
                                label = { Text(key.uppercase()) }
                            )
                        }
                    }

                    if (network == "ws" || network == "httpupgrade" || network == "xhttp") {
                        val netLabel = network.uppercase()
                        OutlinedTextField(
                            value = wsPath,
                            onValueChange = { wsPath = it },
                            label = { Text("$netLabel path (e.g. /ws)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = wsHost,
                            onValueChange = { wsHost = it },
                            label = { Text("$netLabel Host header") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (network == "xhttp") {
                            Text("XHTTP Mode", style = MaterialTheme.typography.labelMedium)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("auto", "packet-up", "stream-up", "stream-one").forEach { mode ->
                                    FilterChip(
                                        selected = xhttpMode.ifBlank { "auto" } == mode,
                                        onClick = { xhttpMode = mode },
                                        label = { Text(mode) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = xhttpExtra,
                                onValueChange = { xhttpExtra = it },
                                label = { Text("XHTTP extra JSON (optional)") },
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else if (network == "grpc") {
                        OutlinedTextField(
                            value = grpcService,
                            onValueChange = { grpcService = it },
                            label = { Text("gRPC service name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Text("Security", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("none" to "None", "tls" to "TLS", "reality" to "REALITY").forEach { (key, label) ->
                            FilterChip(
                                selected = security == key,
                                onClick = { security = key },
                                label = { Text(label) }
                            )
                        }
                    }

                    if (security != "none") {
                        OutlinedTextField(
                            value = sni,
                            onValueChange = { sni = it },
                            label = { Text("SNI / Server name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = fingerprint,
                            onValueChange = { fingerprint = it },
                            label = { Text("uTLS fingerprint (chrome, firefox…)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (security == "reality") {
                        OutlinedTextField(
                            value = pbk,
                            onValueChange = { pbk = it },
                            label = { Text("REALITY public key (pbk)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = sid,
                            onValueChange = { sid = it },
                            label = { Text("REALITY short ID (sid)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (protocol == V2RayProfile.PROTOCOL_VLESS) {
                        OutlinedTextField(
                            value = flow,
                            onValueChange = { flow = it },
                            label = { Text("Flow (e.g. xtls-rprx-vision)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = dnsServers,
                        onValueChange = { dnsServers = it },
                        label = { Text("Custom DNS (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    AceCard {
                        EditorSwitchRow("Allow insecure TLS", allowInsecure) { allowInsecure = it }
                        EditorSwitchRow("Enable Mux", muxEnabled) { muxEnabled = it }
                        EditorSwitchRow("Domain sniffing", sniffingEnabled) { sniffingEnabled = it }
                        EditorSwitchRow("Bypass LAN routes", bypassLan) { bypassLan = it }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Generated Xray configuration",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(jsonText))
                                viewModel.emitToast("JSON copied")
                            }
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                    }
                    OutlinedTextField(
                        value = jsonText,
                        onValueChange = { jsonText = it },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .heightIn(min = 240.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
