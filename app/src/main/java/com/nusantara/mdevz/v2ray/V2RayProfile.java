package com.nusantara.mdevz.v2ray;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * A locally stored V2Ray/Xray tunnel profile (Trojan / VLESS / VMess /
 * Shadowsocks). The full Xray JSON config is kept alongside the Form fields so
 * the editor can round-trip between both tabs without data loss.
 *
 * SECURITY: instances may hold the password/UUID. They are ONLY persisted
 * through V2RayProfileStore, which writes into the app's Keystore-encrypted
 * SecurePreferences store ("SecureData") — the same store the SSH method uses
 * for passwords. Profile data is never logged and never leaves the app.
 */
public class V2RayProfile {

    public static final String PROTOCOL_TROJAN = "trojan";
    public static final String PROTOCOL_VLESS = "vless";
    public static final String PROTOCOL_VMESS = "vmess";
    public static final String PROTOCOL_SHADOWSOCKS = "shadowsocks";

    public String id = "";
    public String name = "";
    public String protocol = PROTOCOL_TROJAN;
    public String address = "";
    public int port = 443;
    /** Trojan password / VLESS-VMess UUID (or short free text) / SS password. */
    public String secret = "";

    // ---- transport ----------------------------------------------------
    /** tcp | ws | httpupgrade | grpc | kcp | h2 | xhttp */
    public String network = "tcp";
    /** Generic path for ws / httpupgrade / h2 / xhttp. */
    public String wsPath = "";
    /** Generic Host header for ws / httpupgrade / h2 / xhttp. */
    public String wsHost = "";
    /** xhttp: mode (auto/packet-up/stream-up/stream-one) and raw "extra" JSON. */
    public String xhttpMode = "";
    public String xhttpExtra = "";
    /** ws: optional max early data (bytes, 0 = off). */
    public int maxEarlyData = 0;
    public String grpcService = "";
    /** gun | multi */
    public String grpcMode = "gun";
    public String grpcAuthority = "";
    /** tcp header type: none | http */
    public String tcpHeaderType = "none";
    /** tcp http header: comma-separated hosts + request path. */
    public String tcpHosts = "";
    public String tcpPath = "";
    /** kcp header type (none/srtp/wechat-video/utp/dtls) + optional seed. */
    public String kcpHeader = "none";
    public String kcpSeed = "";

    // ---- security -----------------------------------------------------
    /** none | tls | reality */
    public String security = "tls";
    public String sni = "";
    /** Off only unless the user explicitly enables it after the risk warning. */
    public boolean allowInsecure = false;
    /** CSV for tls alpn: h2, http/1.1, h3. */
    public String alpn = "";
    /** utls fingerprint: chrome/firefox/safari/ios/android/edge/random/randomized. */
    public String fingerprint = "";
    /** REALITY (required): public key; (optional): short id, spiderX. */
    public String pbk = "";
    public String sid = "";
    public String spx = "";

    // ---- per-protocol auth --------------------------------------------
    /** Shadowsocks method / VMess cipher (auto|aes-128-gcm|chacha20-poly1305|none|zero). */
    public String encryption = "";
    public int alterId = 0;
    /** VLESS flow ("" or xtls-rprx-vision); shown for trojan too (advisory). */
    public String flow = "";
    public String email = "";
    /** Shadowsocks UDP-over-TCP. */
    public boolean uot = false;

    // ---- general ------------------------------------------------------
    public boolean muxEnabled = false;
    public int muxConcurrency = 8;
    /** Outbound user level (default 8, matches the template policy). */
    public int level = 8;

    // ---- advanced ------------------------------------------------------
    /** TLS fragment (freedom outbound): packets / length range / interval. */
    public boolean fragmentEnabled = false;
    public String fragmentPackets = "tlshello";
    public String fragmentLength = "100-200";
    public String fragmentInterval = "10-20";
    /** Inbound sniffing: switch + CSV of http,tls,quic. */
    public boolean sniffingEnabled = false;
    public String sniffingProtos = "http,tls";
    /** CSV of DNS servers (1.1.1.1, 8.8.8.8). */
    public String dnsServers = "";
    /** Routing rule: private/LAN IPs go direct. */
    public boolean bypassLan = false;
    /** none | error | warning | info | debug */
    public String logLevel = "warning";

    // ---- optional payload proxy (HTTP CONNECT / custom payload) --------
    public String proxyHost = "";
    public int proxyPort = 0;
    public String payload = "";

    /** Full Xray config JSON as edited in the JSON tab. */
    public String configJson = "";
    public long createdAt = 0L;

    // ---- server-delivered profiles (backend server list) ---------------
    /** True when the profile was delivered by the backend server list (the
     *  config text came from the get_server_v2ray_config RPC). Such profiles
     *  are never exportable as plain text. */
    public boolean fromServer = false;
    /** servers.id of the delivering server row ("" for local profiles). */
    public String serverId = "";
    /** Locked-profile rules: no editor, no JSON/Form tab, no export, no copy,
     *  details hidden. Always true when the server delivered the profile
     *  with locked=true; local .acei imports default to locked too. */
    public boolean locked = false;
    /** Config expiry (epoch ms, 0 = none). Past this the tunnel is stopped
     *  gracefully and reconnects are refused until a fresh fetch. */
    public long expiresAt = 0L;

    public V2RayProfile() {
        id = java.util.UUID.randomUUID().toString();
        createdAt = System.currentTimeMillis();
    }

    /** True when the profile came from (or is still managed by) the server. */
    public boolean isServerManaged() {
        return fromServer || (serverId != null && serverId.length() > 0);
    }

    /** True when the config expiry (if any) has passed. */
    public boolean isExpired() {
        return expiresAt > 0L && System.currentTimeMillis() > expiresAt;
    }

    public boolean usesPayloadProxy() {
        return (proxyHost != null && proxyHost.trim().length() > 0)
                || (payload != null && payload.trim().length() > 0);
    }

    /** Short uppercase badge text for the server list / profile list. */
    public String badge() {
        if (PROTOCOL_VLESS.equals(protocol)) return "VLESS";
        if (PROTOCOL_VMESS.equals(protocol)) return "VMESS";
        if (PROTOCOL_SHADOWSOCKS.equals(protocol)) return "SS";
        return "TROJAN";
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("name", name);
        o.put("protocol", protocol);
        o.put("address", address);
        o.put("port", port);
        o.put("secret", secret);
        o.put("network", network);
        o.put("wsPath", wsPath);
        o.put("wsHost", wsHost);
        o.put("xhttpMode", xhttpMode);
        o.put("xhttpExtra", xhttpExtra);
        o.put("maxEarlyData", maxEarlyData);
        o.put("grpcService", grpcService);
        o.put("grpcMode", grpcMode);
        o.put("grpcAuthority", grpcAuthority);
        o.put("tcpHeaderType", tcpHeaderType);
        o.put("tcpHosts", tcpHosts);
        o.put("tcpPath", tcpPath);
        o.put("kcpHeader", kcpHeader);
        o.put("kcpSeed", kcpSeed);
        o.put("security", security);
        o.put("sni", sni);
        o.put("allowInsecure", allowInsecure);
        o.put("alpn", alpn);
        o.put("fingerprint", fingerprint);
        o.put("pbk", pbk);
        o.put("sid", sid);
        o.put("spx", spx);
        o.put("encryption", encryption);
        o.put("alterId", alterId);
        o.put("flow", flow);
        o.put("email", email);
        o.put("uot", uot);
        o.put("muxEnabled", muxEnabled);
        o.put("muxConcurrency", muxConcurrency);
        o.put("level", level);
        o.put("fragmentEnabled", fragmentEnabled);
        o.put("fragmentPackets", fragmentPackets);
        o.put("fragmentLength", fragmentLength);
        o.put("fragmentInterval", fragmentInterval);
        o.put("sniffingEnabled", sniffingEnabled);
        o.put("sniffingProtos", sniffingProtos);
        o.put("dnsServers", dnsServers);
        o.put("bypassLan", bypassLan);
        o.put("logLevel", logLevel);
        o.put("proxyHost", proxyHost);
        o.put("proxyPort", proxyPort);
        o.put("payload", payload);
        o.put("configJson", configJson);
        o.put("createdAt", createdAt);
        o.put("fromServer", fromServer);
        o.put("serverId", serverId);
        o.put("locked", locked);
        o.put("expiresAt", expiresAt);
        return o;
    }

    public static V2RayProfile fromJson(JSONObject o) {
        V2RayProfile p = new V2RayProfile();
        p.id = o.optString("id", p.id);
        p.name = o.optString("name", "");
        p.protocol = o.optString("protocol", PROTOCOL_TROJAN);
        p.address = o.optString("address", "");
        p.port = o.optInt("port", 443);
        p.secret = o.optString("secret", "");
        p.network = o.optString("network", "tcp");
        p.wsPath = o.optString("wsPath", "");
        p.wsHost = o.optString("wsHost", "");
        p.xhttpMode = o.optString("xhttpMode", "");
        p.xhttpExtra = o.optString("xhttpExtra", "");
        p.maxEarlyData = o.optInt("maxEarlyData", 0);
        p.grpcService = o.optString("grpcService", "");
        p.grpcMode = o.optString("grpcMode", "gun");
        p.grpcAuthority = o.optString("grpcAuthority", "");
        p.tcpHeaderType = o.optString("tcpHeaderType", "none");
        p.tcpHosts = o.optString("tcpHosts", "");
        p.tcpPath = o.optString("tcpPath", "");
        p.kcpHeader = o.optString("kcpHeader", "none");
        p.kcpSeed = o.optString("kcpSeed", "");
        p.security = o.optString("security", "tls");
        p.sni = o.optString("sni", "");
        p.allowInsecure = o.optBoolean("allowInsecure", false);
        p.alpn = o.optString("alpn", "");
        p.fingerprint = o.optString("fingerprint", "");
        p.pbk = o.optString("pbk", "");
        p.sid = o.optString("sid", "");
        p.spx = o.optString("spx", "");
        p.encryption = o.optString("encryption", "");
        p.alterId = o.optInt("alterId", 0);
        p.flow = o.optString("flow", "");
        p.email = o.optString("email", "");
        p.uot = o.optBoolean("uot", false);
        p.muxEnabled = o.optBoolean("muxEnabled", false);
        p.muxConcurrency = o.optInt("muxConcurrency", 8);
        p.level = o.optInt("level", 8);
        p.fragmentEnabled = o.optBoolean("fragmentEnabled", false);
        p.fragmentPackets = o.optString("fragmentPackets", "tlshello");
        p.fragmentLength = o.optString("fragmentLength", "100-200");
        p.fragmentInterval = o.optString("fragmentInterval", "10-20");
        p.sniffingEnabled = o.optBoolean("sniffingEnabled", false);
        p.sniffingProtos = o.optString("sniffingProtos", "http,tls");
        p.dnsServers = o.optString("dnsServers", "");
        p.bypassLan = o.optBoolean("bypassLan", false);
        p.logLevel = o.optString("logLevel", "warning");
        p.proxyHost = o.optString("proxyHost", "");
        p.proxyPort = o.optInt("proxyPort", 0);
        p.payload = o.optString("payload", "");
        p.configJson = o.optString("configJson", "");
        p.createdAt = o.optLong("createdAt", System.currentTimeMillis());
        p.fromServer = o.optBoolean("fromServer", false);
        p.serverId = o.optString("serverId", "");
        p.locked = o.optBoolean("locked", false);
        p.expiresAt = o.optLong("expiresAt", 0L);
        return p;
    }

    /** Profile summary line for lists (never includes the secret). */
    public String summary() {
        return name + " — " + badge() + " — " + address + ":" + port;
    }
}
