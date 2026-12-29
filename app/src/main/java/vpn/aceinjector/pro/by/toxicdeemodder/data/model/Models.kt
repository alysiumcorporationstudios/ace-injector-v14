package vpn.aceinjector.pro.by.toxicdeemodder.data.model

import org.json.JSONObject
import java.util.UUID

enum class TunnelMethod(
    val id: Int,
    val title: String,
    val shortLabel: String,
    val description: String,
    val supportsPayload: Boolean = false,
    val supportsSni: Boolean = false,
    val supportsProxy: Boolean = false,
    val requiresSsh: Boolean = false,
    val isV2Ray: Boolean = false
) {
    SSH_DIRECT(0, "SSH Direct / Websocket", "SSH Direct", "Direct SSH or WebSocket payload injection", supportsPayload = true, requiresSsh = true),
    SSH_PROXY(1, "SSH / Websocket Proxy", "SSH Proxy", "SSH routed through an HTTP remote proxy", supportsPayload = true, supportsProxy = true, requiresSsh = true),
    SSL_TLS(2, "SSL/TLS (Stunnel)", "SSL/TLS", "Encrypted TLS handshake using SNI spoofing", supportsSni = true, requiresSsh = true),
    SSL_PAYLOAD(3, "SSL / Websocket Payload", "SSL Payload", "TLS connection combined with custom HTTP payload", supportsPayload = true, supportsSni = true, requiresSsh = true),
    SSL_RP(4, "SSL / Websocket Proxy", "SSL Proxy", "TLS proxy tunnel with custom payload headers", supportsPayload = true, supportsSni = true, supportsProxy = true, requiresSsh = true),
    SLOWDNS(5, "SlowDNS (DNSTT)", "SlowDNS", "DNS-over-UDP tunneling with public key auth", requiresSsh = true),
    SSH_SNI(6, "SSH SNI", "SSH SNI", "Direct SSH wrapped in custom SNI hostname", supportsSni = true, requiresSsh = true),
    HYSTERIA2(7, "Hysteria 2 (UDP)", "Hysteria 2", "High-throughput QUIC/UDP congestion tunnel"),
    SSH_UDPGW(8, "SSH UDP (UDPGW)", "SSH UDP", "SSH tunnel with UDP gateway forwarding", requiresSsh = true),
    V2RAY(9, "V2Ray / Xray", "V2Ray", "Trojan, VLESS, VMess, and Shadowsocks profiles", isV2Ray = true);

    companion object {
        fun fromId(id: Int): TunnelMethod = entries.find { it.id == id } ?: SSH_DIRECT
        fun fromServerType(raw: String): TunnelMethod = when (raw.lowercase()) {
            "ssh_direct" -> SSH_DIRECT
            "ssh_proxy" -> SSH_PROXY
            "ssh_sni" -> SSH_SNI
            "pay_ssl", "websocket_ssl", "ws_ssl", "websocket", "ws" -> SSL_PAYLOAD
            "ssl_rp" -> SSL_RP
            "slowdns" -> SLOWDNS
            "hysteria2", "hy2" -> HYSTERIA2
            "ssh_udpgw" -> SSH_UDPGW
            "vless", "vmess", "trojan", "shadowsocks", "ss", "v2ray", "xray" -> V2RAY
            else -> SSL_TLS
        }
    }
}

enum class ConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    PREPARING("Waiting for VPN permission"),
    CONNECTING("Connecting"),
    AUTHENTICATING("Authenticating"),
    CONNECTED("Connected"),
    STOPPING("Stopping");

    val isActive: Boolean
        get() = this == PREPARING || this == CONNECTING || this == AUTHENTICATING || this == CONNECTED
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val message: String
)

enum class LogLevel { INFO, SUCCESS, WARNING, ERROR }

data class ServerEntry(
    val id: String,
    val name: String,
    val description: String = "",
    val tunnelType: String = "ssl_tls",
    val host: String = "",
    val port: Int = 443,
    val username: String = "",
    val password: String = "",
    val payload: String = "",
    val sni: String = "",
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val tag: String = "free",
    val status: String = "online",
    val statusNote: String = "",
    val operatorHint: String = "",
    val locked: Boolean = false,
    val createdAt: String = "",
    val earlyAccessUntil: String = "",
    val latencyMs: Long? = null
) {
    val isPremium: Boolean get() = tag.equals("premium", ignoreCase = true)
    val isV2Ray: Boolean
        get() {
            val t = tunnelType.lowercase()
            return t.contains("trojan") || t.contains("vless") || t.contains("vmess") ||
                t.contains("shadowsock") || t.contains("v2ray") || t.contains("xray") || t == "ss"
        }

    fun subtitle(): String = when {
        isV2Ray -> description.ifBlank { "V2Ray server" }
        description.isNotBlank() -> description
        else -> TunnelMethod.fromServerType(tunnelType).shortLabel
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("description", description)
        put("tunnel_type", tunnelType)
        put("host", host)
        put("port", port)
        put("username", username)
        put("password", password)
        put("payload", payload)
        put("sni", sni)
        put("proxy_host", proxyHost)
        put("proxy_port", proxyPort)
        put("tag", tag)
        put("status", status)
        put("status_note", statusNote)
        put("operator_hint", operatorHint)
        put("locked", locked)
        put("created_at", createdAt)
        put("early_access_until", earlyAccessUntil)
    }

    companion object {
        fun fromJson(o: JSONObject): ServerEntry = ServerEntry(
            id = o.optString("id", o.optString("name", "")),
            name = o.optString("name", "Unnamed server"),
            description = o.optString("description", ""),
            tunnelType = o.optString("tunnel_type", "ssl_tls"),
            host = o.optString("host", ""),
            port = o.optInt("port", 443),
            username = o.optString("username", ""),
            password = o.optString("password", ""),
            payload = o.optString("payload", ""),
            sni = o.optString("sni", ""),
            proxyHost = o.optString("proxy_host", ""),
            proxyPort = o.optInt("proxy_port", 0),
            tag = o.optString("tag", "free"),
            status = o.optString("status", "online"),
            statusNote = o.optString("status_note", ""),
            operatorHint = o.optString("operator", o.optString("operator_hint", "")),
            locked = o.optBoolean("locked", false),
            createdAt = o.optString("created_at", ""),
            earlyAccessUntil = o.optString("early_access_until", "")
        )
    }
}

data class V2RayProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val protocol: String = PROTOCOL_TROJAN,
    val address: String = "",
    val port: Int = 443,
    val secret: String = "",
    val network: String = "tcp",
    val wsPath: String = "",
    val wsHost: String = "",
    val xhttpMode: String = "",
    val xhttpExtra: String = "",
    val grpcService: String = "",
    val grpcMode: String = "gun",
    val tcpHeaderType: String = "none",
    val tcpHosts: String = "",
    val tcpPath: String = "",
    val security: String = "tls",
    val sni: String = "",
    val allowInsecure: Boolean = false,
    val alpn: String = "",
    val fingerprint: String = "",
    val pbk: String = "",
    val sid: String = "",
    val spx: String = "",
    val encryption: String = "",
    val alterId: Int = 0,
    val flow: String = "",
    val muxEnabled: Boolean = false,
    val muxConcurrency: Int = 8,
    val fragmentEnabled: Boolean = false,
    val sniffingEnabled: Boolean = false,
    val dnsServers: String = "",
    val bypassLan: Boolean = false,
    val logLevel: String = "warning",
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val payload: String = "",
    val configJson: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val fromServer: Boolean = false,
    val serverId: String = "",
    val locked: Boolean = false,
    val expiresAt: Long = 0L
) {
    val badge: String
        get() = when (protocol.lowercase()) {
            PROTOCOL_VLESS -> "VLESS"
            PROTOCOL_VMESS -> "VMESS"
            PROTOCOL_SHADOWSOCKS -> "SS"
            else -> "TROJAN"
        }

    val isExpired: Boolean get() = expiresAt > 0L && System.currentTimeMillis() > expiresAt

    fun displaySummary(): String = if (locked) {
        "Details hidden (locked profile)"
    } else {
        "$badge • $address:$port • ${network.uppercase()}"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("protocol", protocol)
        put("address", address)
        put("port", port)
        put("secret", secret)
        put("network", network)
        put("wsPath", wsPath)
        put("wsHost", wsHost)
        put("xhttpMode", xhttpMode)
        put("xhttpExtra", xhttpExtra)
        put("grpcService", grpcService)
        put("grpcMode", grpcMode)
        put("tcpHeaderType", tcpHeaderType)
        put("tcpHosts", tcpHosts)
        put("tcpPath", tcpPath)
        put("security", security)
        put("sni", sni)
        put("allowInsecure", allowInsecure)
        put("alpn", alpn)
        put("fingerprint", fingerprint)
        put("pbk", pbk)
        put("sid", sid)
        put("spx", spx)
        put("encryption", encryption)
        put("alterId", alterId)
        put("flow", flow)
        put("muxEnabled", muxEnabled)
        put("muxConcurrency", muxConcurrency)
        put("fragmentEnabled", fragmentEnabled)
        put("sniffingEnabled", sniffingEnabled)
        put("dnsServers", dnsServers)
        put("bypassLan", bypassLan)
        put("logLevel", logLevel)
        put("proxyHost", proxyHost)
        put("proxyPort", proxyPort)
        put("payload", payload)
        put("configJson", configJson)
        put("createdAt", createdAt)
        put("fromServer", fromServer)
        put("serverId", serverId)
        put("locked", locked)
        put("expiresAt", expiresAt)
    }

    companion object {
        const val PROTOCOL_TROJAN = "trojan"
        const val PROTOCOL_VLESS = "vless"
        const val PROTOCOL_VMESS = "vmess"
        const val PROTOCOL_SHADOWSOCKS = "shadowsocks"

        fun fromJson(o: JSONObject): V2RayProfile = V2RayProfile(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name", ""),
            protocol = o.optString("protocol", PROTOCOL_TROJAN),
            address = o.optString("address", ""),
            port = o.optInt("port", 443),
            secret = o.optString("secret", ""),
            network = o.optString("network", "tcp"),
            wsPath = o.optString("wsPath", ""),
            wsHost = o.optString("wsHost", ""),
            xhttpMode = o.optString("xhttpMode", ""),
            xhttpExtra = o.optString("xhttpExtra", ""),
            grpcService = o.optString("grpcService", ""),
            grpcMode = o.optString("grpcMode", "gun"),
            tcpHeaderType = o.optString("tcpHeaderType", "none"),
            tcpHosts = o.optString("tcpHosts", ""),
            tcpPath = o.optString("tcpPath", ""),
            security = o.optString("security", "tls"),
            sni = o.optString("sni", ""),
            allowInsecure = o.optBoolean("allowInsecure", false),
            alpn = o.optString("alpn", ""),
            fingerprint = o.optString("fingerprint", ""),
            pbk = o.optString("pbk", ""),
            sid = o.optString("sid", ""),
            spx = o.optString("spx", ""),
            encryption = o.optString("encryption", ""),
            alterId = o.optInt("alterId", 0),
            flow = o.optString("flow", ""),
            muxEnabled = o.optBoolean("muxEnabled", false),
            muxConcurrency = o.optInt("muxConcurrency", 8),
            fragmentEnabled = o.optBoolean("fragmentEnabled", false),
            sniffingEnabled = o.optBoolean("sniffingEnabled", false),
            dnsServers = o.optString("dnsServers", ""),
            bypassLan = o.optBoolean("bypassLan", false),
            logLevel = o.optString("logLevel", "warning"),
            proxyHost = o.optString("proxyHost", ""),
            proxyPort = o.optInt("proxyPort", 0),
            payload = o.optString("payload", ""),
            configJson = o.optString("configJson", ""),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            fromServer = o.optBoolean("fromServer", false),
            serverId = o.optString("serverId", ""),
            locked = o.optBoolean("locked", false),
            expiresAt = o.optLong("expiresAt", 0L)
        )
    }
}

data class NotificationItem(
    val id: String,
    val title: String,
    val body: String,
    val type: String = "update", // update | account | promo | alert | server
    val link: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
)

data class CommunityPost(
    val id: Long,
    val username: String,
    val category: String,
    val message: String,
    val status: String = "",
    val adminReply: String = "",
    val helpfulCount: Int = 0,
    val notHelpfulCount: Int = 0,
    val myVote: Int = 0, // 1 helpful, -1 not helpful, 0 none
    val createdAt: String = "",
    val joinedAt: String = "",
    val isMine: Boolean = false,
    val isPremiumAuthor: Boolean = false,
    val viewsCount: Int = 0
)

data class DnsPreset(
    val id: String,
    val name: String,
    val kind: String, // fast | adblock | privacy | family
    val primary: String,
    val secondary: String,
    val description: String = ""
)

data class ConnectSchedule(
    val id: String = UUID.randomUUID().toString(),
    val connectHour: Int = 8,
    val connectMinute: Int = 0,
    val hasDisconnect: Boolean = false,
    val disconnectHour: Int = 22,
    val disconnectMinute: Int = 0,
    val days: Set<Int> = setOf(1, 2, 3, 4, 5), // 1=Mon..7=Sun
    val enabled: Boolean = true
) {
    fun formatConnect(): String = "%02d:%02d".format(connectHour, connectMinute)
    fun formatDisconnect(): String = if (hasDisconnect) "%02d:%02d".format(disconnectHour, disconnectMinute) else "None"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("ch", connectHour)
        put("cm", connectMinute)
        put("hd", hasDisconnect)
        put("dh", disconnectHour)
        put("dm", disconnectMinute)
        put("days", days.sorted().joinToString(","))
        put("enabled", enabled)
    }

    companion object {
        fun fromJson(o: JSONObject): ConnectSchedule = ConnectSchedule(
            id = o.optString("id", UUID.randomUUID().toString()),
            connectHour = o.optInt("ch", 8),
            connectMinute = o.optInt("cm", 0),
            hasDisconnect = o.optBoolean("hd", false),
            disconnectHour = o.optInt("dh", 22),
            disconnectMinute = o.optInt("dm", 0),
            days = o.optString("days", "1,2,3,4,5")
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .toSet(),
            enabled = o.optBoolean("enabled", true)
        )
    }
}

data class UsageDay(
    val dateKey: String, // yyyyMMdd
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val durationMs: Long = 0L,
    val sessions: Int = 0
) {
    val totalBytes: Long get() = rxBytes + txBytes
}

data class ServerUsage(
    val serverName: String,
    val bytes: Long = 0L,
    val sessions: Int = 0
)

data class AccountProfile(
    val isAuthenticated: Boolean = false,
    val isGuest: Boolean = true,
    val userId: String = "",
    val email: String = "",
    val displayName: String = "Guest session",
    val username: String = "",
    val plan: String = "free",
    val planExpiresAtMs: Long = 0L,
    val referralCode: String = "",
    val invitedCount: Int = 0,
    val premiumEffective: Boolean? = null
) {
    val isPremium: Boolean
        get() = premiumEffective ?: (
            plan.equals("premium", ignoreCase = true) &&
                (planExpiresAtMs == 0L || planExpiresAtMs > System.currentTimeMillis())
            )
}

data class DeviceInfo(
    val id: String,
    val name: String,
    val model: String,
    val lastSeen: String,
    val isCurrent: Boolean = false
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SecurityReportItem(
    val title: String,
    val detail: String,
    val passed: Boolean
)

/**
 * Server-pushed announcement pulled from Supabase `public.announcements`.
 * Supports optional hero image URL plus dynamic buttons (OK, Visit, Close)
 * depending on the announcement fields/placeholders.
 */
data class Announcement(
    val id: Long,
    val title: String,
    val body: String,
    val imageUrl: String = "",
    val badge: String = "ANNOUNCEMENT",
    val showOk: Boolean = true,
    val okLabel: String = "OK",
    val visitUrl: String = "",
    val visitLabel: String = "Visit",
    val showClose: Boolean = true,
    val dismissible: Boolean = true,
    val targetPlan: String = "all", // all | free | premium
    val minVersionCode: Int = 0,
    val priority: Int = 0,
    val expiresAtMs: Long = 0L,
    val createdAtMs: Long = 0L
) {
    val hasValidVisitUrl: Boolean
        get() = visitUrl.startsWith("https://", ignoreCase = true) ||
            visitUrl.startsWith("http://", ignoreCase = true)

    val hasValidImageUrl: Boolean
        get() = imageUrl.startsWith("https://", ignoreCase = true)

    fun isEligible(
        isPremium: Boolean,
        versionCode: Int,
        dismissedIds: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (id.toString() in dismissedIds) return false
        if (expiresAtMs > 0L && expiresAtMs <= nowMs) return false
        if (minVersionCode > 0 && versionCode < minVersionCode) return false
        return when (targetPlan.lowercase()) {
            "premium" -> isPremium
            "free" -> !isPremium
            else -> true
        }
    }

    companion object {
        fun fromJson(o: JSONObject, parseIso: (String) -> Long = { 0L }): Announcement? {
            val id = o.optLong("id", 0L)
            val title = o.optString("title", "").trim()
            val body = o.optString("body", "").trim()
            if (id <= 0L || (title.isBlank() && body.isBlank())) return null

            val rawVisitUrl = o.optString("visit_url", o.optString("action_url", "")).trim()
                .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
            val rawImageUrl = o.optString("image_url", "").trim()
                .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
            val rawOkLabel = o.optString("primary_button_label", o.optString("ok_label", "")).trim()
                .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
            val rawVisitLabel = o.optString("visit_button_label", o.optString("visit_label", "")).trim()
                .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
            val hasExplicitShowOk = o.has("show_ok")
            val showOk = if (hasExplicitShowOk) {
                o.optBoolean("show_ok", true)
            } else {
                rawOkLabel.isNotBlank() || rawVisitUrl.isBlank() || o.optBoolean("show_close", true)
            }
            val rawBadge = o.optString("badge", "ANNOUNCEMENT").trim()
                .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
                .ifBlank { "ANNOUNCEMENT" }

            return Announcement(
                id = id,
                title = title.ifBlank { "Announcement" },
                body = body,
                imageUrl = rawImageUrl,
                badge = rawBadge,
                showOk = showOk,
                okLabel = rawOkLabel.ifBlank { "OK" },
                visitUrl = rawVisitUrl,
                visitLabel = rawVisitLabel.ifBlank { "Visit" },
                showClose = o.optBoolean("show_close", true),
                dismissible = o.optBoolean("dismissible", true),
                targetPlan = o.optString("target_plan", "all").trim().lowercase().ifBlank { "all" },
                minVersionCode = o.optInt("min_version_code", 0),
                priority = o.optInt("priority", 0),
                expiresAtMs = parseIso(o.optString("expires_at", "")),
                createdAtMs = parseIso(o.optString("created_at", ""))
            )
        }
    }
}

