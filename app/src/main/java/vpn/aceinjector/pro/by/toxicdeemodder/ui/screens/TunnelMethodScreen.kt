package vpn.aceinjector.pro.by.toxicdeemodder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceUiState
import vpn.aceinjector.pro.by.toxicdeemodder.ui.AceViewModel
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceInlineBannerCard
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceScreenHeader
import vpn.aceinjector.pro.by.toxicdeemodder.ui.components.AceSectionLabel

@Composable
fun TunnelMethodScreen(
    state: AceUiState,
    viewModel: AceViewModel,
    onOpenV2RayProfiles: () -> Unit,
    onBack: () -> Unit
) {
    val locked = state.settings.configLocked
    var selected by remember(state.settings.tunnelMethod) { mutableStateOf(state.settings.tunnelMethod) }
    var sniHost by remember(state.settings.sniHost) { mutableStateOf(state.settings.sniHost) }
    var udpgw by remember(state.settings.udpgwAddr) { mutableStateOf(state.settings.udpgwAddr) }
    var hy2 by remember(state.settings.hy2Endpoint) { mutableStateOf(state.settings.hy2Endpoint) }
    var dnsSrv by remember(state.settings.slowDnsServer) { mutableStateOf(state.settings.slowDnsServer) }
    var dnsPub by remember(state.settings.slowDnsPubKey) { mutableStateOf(state.settings.slowDnsPubKey) }
    var dnsNs by remember(state.settings.slowDnsNs) { mutableStateOf(state.settings.slowDnsNs) }

    Column(modifier = Modifier.fillMaxSize()) {
        AceScreenHeader(
            title = "Tunnel Method",
            subtitle = if (locked) "Locked configuration — fields hidden" else "Choose protocol & transport parameters",
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TunnelMethod.entries.forEach { method ->
                AceCard(onClick = { if (!locked) selected = method }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = selected == method,
                            onClick = { if (!locked) selected = method },
                            enabled = !locked
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(method.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                method.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            AceInlineBannerCard(
                isPremium = state.account.isPremium,
                adsInitialized = state.adState.initialized
            )

            if (locked) {
                AceSectionLabel("Locked Parameters")
                AceCard {
                    Text(
                        text = "Details are hidden (••••••) because this configuration is locked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                if (selected.supportsSni) {
                    AceSectionLabel("SNI Host")
                    AceCard {
                        OutlinedTextField(
                            value = sniHost,
                            onValueChange = { sniHost = it },
                            label = { Text("Custom SNI Hostname") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (selected == TunnelMethod.SSH_UDPGW) {
                    AceSectionLabel("UDPGW Parameters")
                    AceCard {
                        OutlinedTextField(
                            value = udpgw,
                            onValueChange = { udpgw = it },
                            label = { Text("UDP Gateway (host:port)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (selected == TunnelMethod.HYSTERIA2) {
                    AceSectionLabel("Hysteria 2 Endpoint")
                    AceCard {
                        OutlinedTextField(
                            value = hy2,
                            onValueChange = { hy2 = it },
                            label = { Text("Server endpoint (host:port)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (selected == TunnelMethod.SLOWDNS) {
                    AceSectionLabel("SlowDNS (DNSTT) Options")
                    AceCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = dnsSrv, onValueChange = { dnsSrv = it }, label = { Text("DNS IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = dnsNs, onValueChange = { dnsNs = it }, label = { Text("Nameserver Domain") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = dnsPub, onValueChange = { dnsPub = it }, label = { Text("Public Key") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                if (selected == TunnelMethod.V2RAY) {
                    AceSectionLabel("V2Ray / Xray")
                    AceCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${state.v2rayProfiles.size} encrypted profile(s) stored locally.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(onClick = onOpenV2RayProfiles, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                                Text("Manage V2Ray Profiles")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        viewModel.updateTunnelMethod(selected)
                        if (selected.supportsSni) viewModel.updateSni(sniHost)
                        viewModel.updateExtraMethodParams(udpgw, hy2, dnsSrv, dnsPub, dnsNs)
                        viewModel.emitToast("Tunnel method saved")
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Save Method")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
