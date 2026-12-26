package vpn.aceinjector.pro.by.toxicdeemodder.data.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.preference.PreferenceManager
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ConnectionState
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.LogLevel
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.ServerEntry
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.TunnelMethod
import vpn.aceinjector.pro.by.toxicdeemodder.data.model.V2RayProfile
import vpn.aceinjector.pro.by.toxicdeemodder.data.storage.AppSettingsSnapshot
import com.nusantara.injector.util.TrafficMonitor
import com.nusantara.injector.util.UsageRecorder
import com.nusantara.injector.v2ray.AceServerV2Ray
import com.nusantara.injector.v2ray.AceV2RayBridge
import com.nusantara.mdevz.config.Settings
import com.nusantara.mdevz.config.SettingsConstants
import com.nusantara.mdevz.logger.ConnectionStatus
import com.nusantara.mdevz.logger.SkStatus
import com.nusantara.mdevz.tunnel.TunnelManagerHelper
import com.nusantara.mdevz.v2ray.V2RayProfileStore
import com.nusantara.mdevz.v2ray.V2RayProfile as CoreV2RayProfile
import org.json.JSONObject

/**
 * Direct bridge between the Jetpack Compose UI layer and the real ported
 * SSH/SSL/SlowDNS/UDPGW/V2Ray engines (`com.nusantara.mdevz`, `com.v2ray.ang`,
 * `com.trilead.ssh2`, and `libv2ray`). Zero simulated state.
 */
object RealEngineBridge {

    fun toCoreTunnelType(method: TunnelMethod): Int = when (method) {
        TunnelMethod.SSH_DIRECT -> SettingsConstants.bTUNNEL_TYPE_SSH_DIRECT
        TunnelMethod.SSH_PROXY -> SettingsConstants.bTUNNEL_TYPE_SSH_PROXY
        TunnelMethod.SSL_TLS -> SettingsConstants.bTUNNEL_TYPE_SSH_SSLTUNNEL
        TunnelMethod.SSL_PAYLOAD -> SettingsConstants.bTUNNEL_TYPE_PAY_SSL
        TunnelMethod.SSL_RP -> SettingsConstants.bTUNNEL_TYPE_SSL_RP
        TunnelMethod.SLOWDNS -> SettingsConstants.bTUNNEL_TYPE_SLOWDNS
        TunnelMethod.SSH_SNI -> SettingsConstants.bTUNNEL_TYPE_SSH_SNI
        TunnelMethod.HYSTERIA2 -> SettingsConstants.bTUNNEL_TYPE_HYSTERIA2
        TunnelMethod.SSH_UDPGW -> SettingsConstants.bTUNNEL_TYPE_SSH_UDPGW
        TunnelMethod.V2RAY -> SettingsConstants.bTUNNEL_TYPE_V2RAY
    }

    /** Copies active UI settings and credentials into the real engine's Settings store. */
    fun syncSettings(
        context: Context,
        s: AppSettingsSnapshot,
        sshPassword: String,
        activeProfile: V2RayProfile?
    ) {
        val coreSettings = Settings(context)
        val priv = coreSettings.prefsPrivate.edit()
        val pub = PreferenceManager.getDefaultSharedPreferences(context).edit()

        val coreType = toCoreTunnelType(s.tunnelMethod)
        priv.putInt(SettingsConstants.TUNNELTYPE_KEY, coreType)
        pub.putInt(SettingsConstants.TUNNELTYPE_KEY, coreType)

        // SSH / SSL / Payload / Proxy / SNI
        priv.putString(SettingsConstants.SERVIDOR_KEY, s.sshHost.trim())
        priv.putString(SettingsConstants.SERVIDOR_PORTA_KEY, s.sshPort.toString())
        priv.putString(SettingsConstants.USUARIO_KEY, s.sshUsername.trim())
        priv.putString(SettingsConstants.SENHA_KEY, sshPassword)
        priv.putString(SettingsConstants.PROXY_IP_KEY, s.proxyHost.trim())
        priv.putString(SettingsConstants.PROXY_PORTA_KEY, s.proxyPort.toString())
        priv.putString(SettingsConstants.CUSTOM_SNI, s.sniHost.trim())
        priv.putString(
            SettingsConstants.CUSTOM_PAYLOAD_KEY,
            if (s.customPayload && s.payload.isNotBlank()) s.payload else SettingsConstants.PAYLOAD_DEFAULT
        )
        priv.putBoolean(SettingsConstants.PROXY_USAR_DEFAULT_PAYLOAD, !s.customPayload)
        priv.putBoolean(SettingsConstants.CONFIG_PROTEGER_KEY, s.configLocked)

        // SlowDNS & UDPGW
        priv.putString(SettingsConstants.NAMESERVER_KEY, s.slowDnsNs.trim())
        priv.putString(SettingsConstants.CHAVE_KEY, s.slowDnsPubKey.trim())
        priv.putString(SettingsConstants.DNS_KEY, s.slowDnsServer.trim())
        pub.putBoolean(SettingsConstants.UDPFORWARD_KEY, s.udpForward)
        pub.putString(
            SettingsConstants.UDPRESOLVER_KEY,
            s.udpgwAddr.ifBlank { "127.0.0.1:7300" }
        )

        // Hysteria2 endpoint (server:port when configured)
        if (s.hy2Endpoint.isNotBlank()) {
            val parts = s.hy2Endpoint.split(":")
            priv.putString(SettingsConstants.HY2_SERVER_KEY, parts[0].trim())
            if (parts.size > 1) {
                priv.putString(SettingsConstants.HY2_PORT_KEY, parts[1].trim())
            }
        }

        // DNS forwarding
        pub.putBoolean(SettingsConstants.DNSFORWARD_KEY, s.dnsForward)
        if (s.dnsPrimary.isNotBlank()) {
            pub.putString(SettingsConstants.DNSRESOLVER_KEY1, s.dnsPrimary.trim())
            priv.putString(SettingsConstants.DNSRESOLVER_KEY1, s.dnsPrimary.trim())
            pub.putString(SettingsConstants.DNSTYPE_KEY, SettingsConstants.DNS_CUSTOM_KEY)
        }
        if (s.dnsSecondary.isNotBlank()) {
            pub.putString(SettingsConstants.DNSRESOLVER_KEY2, s.dnsSecondary.trim())
            priv.putString(SettingsConstants.DNSRESOLVER_KEY2, s.dnsSecondary.trim())
        }

        // Split tunneling (per-app proxy) — engine expects newline-separated String, not StringSet
        val filterEnabled = s.splitApps.isNotEmpty()
        val filterAppsStr = s.splitApps.joinToString("\n")
        pub.putBoolean(SettingsConstants.FILTER_APPS, filterEnabled)
        pub.putBoolean(SettingsConstants.FILTER_BYPASS_MODE, s.splitBypassMode)
        pub.putString(SettingsConstants.FILTER_APPS_LIST, filterAppsStr)
        priv.putBoolean(SettingsConstants.FILTER_APPS, filterEnabled)
        priv.putBoolean(SettingsConstants.FILTER_BYPASS_MODE, s.splitBypassMode)
        priv.putString(SettingsConstants.FILTER_APPS_LIST, filterAppsStr)

        // Advanced flags
        pub.putBoolean(SettingsConstants.SSH_COMPRESSION, s.dataCompression)
        pub.putBoolean(SettingsConstants.AUTO_PINGER, s.autoPing)
        pub.putBoolean(SettingsConstants.DISABLE_DELAY_KEY, false)
        pub.putBoolean(SettingsConstants.AUTO_CLEAR_LOGS_KEY, s.autoClearLogs)
        priv.putString(SettingsConstants.PORTA_LOCAL_KEY, "1080")
        pub.putString(SettingsConstants.MAXIMO_THREADS_KEY, "8")

        // Global Speed Boost (Turbo Mode), MUX override & SSH buffer preferences
        priv.putBoolean(SettingsConstants.SPEED_BOOST_KEY, s.speedBoostEnabled)
        pub.putBoolean(SettingsConstants.SPEED_BOOST_KEY, s.speedBoostEnabled)
        val normalizedMux = when (s.globalMuxMode.lowercase()) {
            SettingsConstants.MUX_MODE_OFF -> SettingsConstants.MUX_MODE_OFF
            SettingsConstants.MUX_MODE_ON -> SettingsConstants.MUX_MODE_ON
            else -> SettingsConstants.MUX_MODE_DEFAULT
        }
        priv.putString(SettingsConstants.GLOBAL_MUX_MODE_KEY, normalizedMux)
        pub.putString(SettingsConstants.GLOBAL_MUX_MODE_KEY, normalizedMux)
        priv.putInt(SettingsConstants.SSH_SEND_BUFFER_KB, s.bufferSendKb)
        pub.putInt(SettingsConstants.SSH_SEND_BUFFER_KB, s.bufferSendKb)
        priv.putInt(SettingsConstants.SSH_RECV_BUFFER_KB, s.bufferRecvKb)
        pub.putInt(SettingsConstants.SSH_RECV_BUFFER_KB, s.bufferRecvKb)

        priv.apply()
        pub.apply()

        // Mirror active V2Ray profile into the real encrypted V2RayProfileStore
        if (s.tunnelMethod == TunnelMethod.V2RAY && activeProfile != null) {
            val coreProfile = toCoreV2RayProfile(activeProfile)
            val savedId = V2RayProfileStore.save(context, coreProfile)
            V2RayProfileStore.setActive(context, savedId)
        }
    }

    fun toCoreV2RayProfile(p: V2RayProfile): CoreV2RayProfile = CoreV2RayProfile().apply {
        id = p.id
        name = p.name
        protocol = p.protocol
        address = p.address
        port = p.port
        secret = p.secret
        network = p.network
        wsPath = p.wsPath
        wsHost = p.wsHost
        xhttpMode = p.xhttpMode
        xhttpExtra = p.xhttpExtra
        grpcService = p.grpcService
        grpcMode = p.grpcMode
        tcpHeaderType = p.tcpHeaderType
        tcpHosts = p.tcpHosts
        tcpPath = p.tcpPath
        security = p.security
        sni = p.sni
        allowInsecure = p.allowInsecure
        alpn = p.alpn
        fingerprint = p.fingerprint
        pbk = p.pbk
        sid = p.sid
        spx = p.spx
        encryption = p.encryption
        alterId = p.alterId
        flow = p.flow
        muxEnabled = p.muxEnabled
        muxConcurrency = p.muxConcurrency
        fragmentEnabled = p.fragmentEnabled
        sniffingEnabled = p.sniffingEnabled
        dnsServers = p.dnsServers
        bypassLan = p.bypassLan
        logLevel = p.logLevel
        proxyHost = p.proxyHost
        proxyPort = p.proxyPort
        payload = p.payload
        configJson = p.configJson.ifBlank { V2RayLinkParser.buildConfigJson(p) }
        createdAt = p.createdAt
        fromServer = p.fromServer
        serverId = p.serverId
        locked = p.locked
        expiresAt = p.expiresAt
    }

    /** Returns a VpnService permission Intent if the user hasn't granted VPN consent yet. */
    fun prepareVpn(context: Context): Intent? = VpnService.prepare(context)

    fun startRealTunnel(
        context: Context,
        settings: AppSettingsSnapshot,
        sshPassword: String,
        activeV2RayProfile: V2RayProfile?
    ) {
        syncSettings(context, settings, sshPassword, activeV2RayProfile)
        UsageRecorder.setServerId(settings.activeServerName.ifBlank { settings.sshHost })
        TunnelManagerHelper.startSocksHttp(context)
    }

    fun stopRealTunnel(context: Context) {
        runCatching { AceServerV2Ray.clearInMemory() }
        runCatching { TunnelManagerHelper.stopSocksHttp(context) }
        runCatching { AceV2RayBridge.stop(context) }
    }

    fun connectServerV2Ray(
        activity: Activity,
        server: ServerEntry,
        onResult: (kind: String, message: String) -> Unit
    ) {
        val row = JSONObject().apply {
            put("id", server.id)
            put("name", server.name)
            put("tag", server.tag)
            put("tunnel_type", server.tunnelType)
            put("description", server.description)
            put("status", server.status)
        }
        AceServerV2Ray.connect(activity, row) { kind, message ->
            onResult(kind ?: "error", message ?: "")
        }
    }

    fun isTunnelActive(): Boolean = SkStatus.isTunnelActive() || AceV2RayBridge.isRunning()

    fun mapStatus(level: ConnectionStatus?): ConnectionState = when (level) {
        ConnectionStatus.LEVEL_CONNECTED -> ConnectionState.CONNECTED
        ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED,
        ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET,
        ConnectionStatus.LEVEL_AUTH_FAILED -> ConnectionState.AUTHENTICATING
        ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT -> ConnectionState.PREPARING
        ConnectionStatus.LEVEL_START,
        ConnectionStatus.LEVEL_NONETWORK -> ConnectionState.CONNECTING
        ConnectionStatus.LEVEL_NOTCONNECTED,
        ConnectionStatus.UNKNOWN_LEVEL,
        null -> ConnectionState.DISCONNECTED
    }

    fun mapLogLevel(coreLevel: SkStatus.LogLevel?): LogLevel = when (coreLevel) {
        SkStatus.LogLevel.ERROR -> LogLevel.ERROR
        SkStatus.LogLevel.WARNING -> LogLevel.WARNING
        SkStatus.LogLevel.DEBUG,
        SkStatus.LogLevel.VERBOSE,
        SkStatus.LogLevel.INFO,
        null -> LogLevel.INFO
    }

    fun readDownTotal(): Long = TrafficMonitor.sessionDownTotal()
    fun readUpTotal(): Long = TrafficMonitor.sessionUpTotal()
}
