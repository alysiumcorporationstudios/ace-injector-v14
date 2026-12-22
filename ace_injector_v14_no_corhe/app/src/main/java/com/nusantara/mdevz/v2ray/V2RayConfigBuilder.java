package com.nusantara.mdevz.v2ray;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.ServerSocket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Xray config JSON helpers — the single source of truth for the Form tab:
 *
 *  - validate()      : strict JSON validation with a line number in the error
 *  - applyForm()     : Form-tab fields -> complete config JSON for every
 *                      protocol (trojan/vless/vmess/shadowsocks) x transport
 *                      (tcp/ws/httpupgrade/grpc/kcp/h2/xhttp) x security
 *                      (none/tls/reality). Optional empty fields are OMITTED,
 *                      never sent as "" (required fields are always written).
 *  - readForm()      : config JSON -> Form fields (two-way sync)
 *  - validateProfile(): per-field validation for the editor's inline errors
 *  - buildRuntime()  : replaces $SOCKS5_LISTEN_* / $HTTP_LISTEN_* placeholders
 *                      (quoted or bare) with real values, forces the local
 *                      socks + http inbounds onto free ports, sanitizes every
 *                      field Xray-core does not define, and wires the optional
 *                      payload relay.
 *
 * Outbound format: the CLASSIC nested form (settings.vnext / settings.servers)
 * — the long-standing format the bundled Xray-core v26.11.9 accepts for all
 * four protocols.
 */
public final class V2RayConfigBuilder {

    private V2RayConfigBuilder() {}

    public static final String[] TRANSPORTS =
            {"tcp", "ws", "httpupgrade", "grpc", "kcp", "h2", "xhttp"};
    public static final String[] SECURITY_MODES = {"none", "tls", "reality"};
    public static final String[] VMESS_CIPHERS =
            {"auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero"};
    public static final String[] SS_METHODS =
            {"aes-128-gcm", "aes-256-gcm", "chacha20-ietf-poly1305",
             "chacha20-poly1305", "xchacha20-ietf-poly1305", "xchacha20-poly1305",
             "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm",
             "2022-blake3-chacha20-poly1305"};
    public static final String[] FINGERPRINTS =
            {"", "chrome", "firefox", "safari", "ios", "android", "edge",
             "random", "randomized"};
    public static final String[] LOG_LEVELS =
            {"none", "error", "warning", "info", "debug"};

    // ACE: Bypass LAN switch emits an explicit CIDR list instead of
    // "geoip:private" — the geo rule needs geoip.dat on the device and broke
    // every connect with "illegal ip rule: geoip:private > failed to open
    // geoip.dat" when the file was missing. A CIDR list needs no data file.
    public static final String[] BYPASS_LAN_CIDRS =
            {"10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
             "169.254.0.0/16", "fc00::/7", "fe80::/10"};

    // ------------------------------------------------------------------
    // Validation
    // ------------------------------------------------------------------

    /** Thrown for invalid JSON / unusable configs. */
    public static class InvalidConfigException extends Exception {
        public InvalidConfigException(String msg) { super(msg); }
    }

    private static final Pattern CHAR_OFFSET = Pattern.compile("character (\\d+)");
    private static final Pattern RANGE = Pattern.compile("^\\d+(-\\d+)?$");

    /** Parses jsonText; on failure throws with "line N: reason". */
    public static JSONObject parseStrict(String jsonText) throws InvalidConfigException {
        if (jsonText == null || jsonText.trim().length() == 0) {
            throw new InvalidConfigException("empty configuration");
        }
        try {
            return new JSONObject(jsonText);
        } catch (JSONException e) {
            String msg = e.getMessage() == null ? "malformed JSON" : e.getMessage();
            // Strip any raw-text tail: error reasons never echo config content.
            int cut = msg.indexOf(" of ");
            if (cut > 0) msg = msg.substring(0, cut);
            int line = -1;
            try {
                Matcher m = CHAR_OFFSET.matcher(msg);
                if (m.find()) {
                    int offset = Integer.parseInt(m.group(1));
                    if (offset >= 0 && offset < jsonText.length()) {
                        line = 1;
                        for (int i = 0; i < offset && i < jsonText.length(); i++) {
                            if (jsonText.charAt(i) == '\n') line++;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            throw new InvalidConfigException(line > 0
                    ? "line " + line + ": " + msg
                    : msg);
        }
    }

    /** Full validation: valid JSON + one recognised outbound protocol. */
    public static void validate(String jsonText) throws InvalidConfigException {
        JSONObject root = parseStrict(jsonText);
        JSONArray outbounds = root.optJSONArray("outbounds");
        if (outbounds == null || outbounds.length() == 0) {
            throw new InvalidConfigException("no \"outbounds\" array found");
        }
        for (int i = 0; i < outbounds.length(); i++) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob != null && isSupportedProtocol(ob.optString("protocol", ""))) {
                return;
            }
        }
        throw new InvalidConfigException(
                "no outbound with protocol trojan/vless/vmess/shadowsocks found");
    }

    public static boolean isSupportedProtocol(String p) {
        return V2RayProfile.PROTOCOL_TROJAN.equals(p)
                || V2RayProfile.PROTOCOL_VLESS.equals(p)
                || V2RayProfile.PROTOCOL_VMESS.equals(p)
                || V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(p);
    }

    /** First outbound whose protocol is one of the four supported ones. */
    public static JSONObject mainOutbound(JSONObject root) {
        JSONArray outbounds = root.optJSONArray("outbounds");
        if (outbounds == null) return null;
        for (int i = 0; i < outbounds.length(); i++) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob != null && isSupportedProtocol(ob.optString("protocol", ""))) {
                return ob;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Per-field validation (inline errors in the Form tab)
    // ------------------------------------------------------------------

    private static String nz(String s) { return s == null ? "" : s.trim(); }

    /**
     * Field-level validation shared by the editor (inline errors) and the
     * tests. Returns an EMPTY list when the profile is ready to generate.
     * Keys are returned as "field: message".
     */
    public static List<String> validateProfile(V2RayProfile p) {
        List<String> errors = new ArrayList<>();
        if (nz(p.address).length() == 0) {
            errors.add("address: Address is required");
        }
        if (p.port < 1 || p.port > 65535) {
            errors.add("port: Port must be 1-65535");
        }
        boolean ss = V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(p.protocol);
        boolean vmess = V2RayProfile.PROTOCOL_VMESS.equals(p.protocol);
        boolean vless = V2RayProfile.PROTOCOL_VLESS.equals(p.protocol);
        boolean trojan = V2RayProfile.PROTOCOL_TROJAN.equals(p.protocol);

        // Core rules (verified against Xray v26.11.9):
        //  - trojan / vless are prohibited without TLS (or REALITY);
        //  - REALITY works with tcp, grpc and xhttp only;
        //  - the h2 transport was REMOVED in v26 (migrated into xhttp).
        if ((trojan || vless) && "none".equals(nz(p.security))) {
            errors.add("security: " + (trojan ? "Trojan" : "VLESS")
                    + " requires TLS or REALITY (the core refuses plain "
                    + (trojan ? "Trojan" : "VLESS") + ")");
        }
        if ("reality".equals(nz(p.security))
                && indexOf(new String[]{"tcp", "grpc", "xhttp"}, nz(p.network)) < 0) {
            errors.add("network: REALITY works with tcp, grpc or xhttp only");
        }
        if ("h2".equals(nz(p.network))) {
            errors.add("network: h2 transport was removed in Xray v26 — use xhttp");
        }

        if (vmess || vless) {
            if (!Uuid5.isAcceptableId(p.secret)) {
                errors.add("secret: ID must be a UUID or free text up to 30 bytes");
            }
            if (vmess) {
                String c = nz(p.encryption).length() == 0 ? "auto" : nz(p.encryption);
                if (indexOf(VMESS_CIPHERS, c) < 0) {
                    errors.add("encryption: Unknown VMess cipher");
                }
            }
        } else if (nz(p.secret).length() == 0) {
            errors.add("secret: " + (ss ? "Password is required" : "Password is required"));
        }
        if (ss && nz(p.encryption).length() > 0
                && indexOf(SS_METHODS, nz(p.encryption)) < 0) {
            errors.add("encryption: Unknown Shadowsocks method");
        }
        // SS-2022 methods require a base64 key: 16 bytes for aes-128,
        // 32 bytes for aes-256 / chacha20 (the core refuses anything else).
        if (ss && nz(p.encryption).startsWith("2022-")) {
            int want = nz(p.encryption).contains("aes-128") ? 16 : 32;
            String problem = checkSs2022Key(nz(p.secret), want);
            if (problem != null) {
                errors.add("secret: " + problem);
            }
        }

        // security
        if ("reality".equals(nz(p.security))) {
            if (!(vless || trojan)) {
                errors.add("security: REALITY is only available for VLESS and Trojan");
            }
            if (nz(p.pbk).length() == 0) {
                errors.add("pbk: REALITY public key is required");
            }
            if (nz(p.sid).length() > 0) {
                if (!p.sid.matches("[0-9a-fA-F]{1,8}")) {
                    errors.add("sid: Short ID must be 1-8 hex characters");
                }
            }
        }

        // transport
        if (indexOf(TRANSPORTS, nz(p.network)) < 0) {
            errors.add("network: Unknown transport");
        } else {
            String path = nz(p.wsPath);
            boolean pathTransport = "ws".equals(p.network)
                    || "httpupgrade".equals(p.network)
                    || "h2".equals(p.network)
                    || "xhttp".equals(p.network);
            if (pathTransport && path.length() > 0 && !path.startsWith("/")) {
                errors.add("wsPath: Path must start with /");
            }
            if ("grpc".equals(p.network) && nz(p.grpcService).length() == 0) {
                errors.add("grpcService: gRPC serviceName is required");
            }
            if ("grpc".equals(p.network) && indexOf(new String[]{"gun", "multi"},
                    nz(p.grpcMode).length() == 0 ? "gun" : nz(p.grpcMode)) < 0) {
                errors.add("grpcMode: Mode must be gun or multi");
            }
            if ("tcp".equals(p.network) && "http".equals(nz(p.tcpHeaderType))) {
                if (nz(p.tcpHosts).length() == 0) {
                    errors.add("tcpHosts: HTTP header needs at least one host");
                }
            }
            if ("kcp".equals(p.network) && nz(p.kcpHeader).length() > 0
                    && indexOf(new String[]{"none", "srtp", "wechat-video", "utp", "dtls"},
                    nz(p.kcpHeader)) < 0) {
                errors.add("kcpHeader: Unknown kcp header type");
            }
        }

        // advanced
        if (p.fragmentEnabled) {
            if (!RANGE.matcher(nz(p.fragmentLength)).matches()) {
                errors.add("fragmentLength: Use a number or range like 100-200");
            }
            if (!RANGE.matcher(nz(p.fragmentInterval)).matches()) {
                errors.add("fragmentInterval: Use a number or range like 10-20");
            }
        }
        return errors;
    }

    private static int indexOf(String[] arr, String v) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(v)) return i;
        }
        return -1;
    }

    /** Returns an error message when the SS-2022 key is malformed, else null. */
    private static String checkSs2022Key(String password, int wantBytes) {
        if (password.length() == 0) return null; // "password required" covers this
        byte[] decoded;
        try {
            decoded = android.util.Base64.decode(password,
                    android.util.Base64.DEFAULT);
        } catch (Exception e) {
            return "2022 methods need a base64 key of " + wantBytes + " bytes";
        }
        if (decoded.length != wantBytes) {
            return "2022 methods need a base64 key of " + wantBytes
                    + " bytes (got " + decoded.length + ")";
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Form -> JSON (complete generator)
    // ------------------------------------------------------------------

    /**
     * Rebuilds the main outbound + streamSettings + mux + dns/routing/sniffing
     * + fragment from the Form fields. Idempotent: running it twice yields the
     * same JSON. Optional empty values are omitted, not written as "".
     */
    public static void applyForm(JSONObject root, V2RayProfile p) throws Exception {
        JSONObject ob = mainOutbound(root);
        if (ob == null) throw new InvalidConfigException("no supported outbound to edit");
        String proto = isSupportedProtocol(ob.optString("protocol", ""))
                ? ob.optString("protocol") : p.protocol;

        // ---- settings block per protocol --------------------------------
        JSONObject server = new JSONObject();
        server.put("address", nz(p.address));
        server.put("port", p.port);
        JSONObject user = new JSONObject();

        JSONObject settings = new JSONObject();
        if (V2RayProfile.PROTOCOL_VLESS.equals(proto)
                || V2RayProfile.PROTOCOL_VMESS.equals(proto)) {
            user.put("id", nz(p.secret));
            user.put("level", p.level);
            if (V2RayProfile.PROTOCOL_VMESS.equals(proto)) {
                user.put("alterId", p.alterId);
                String cipher = nz(p.encryption).length() == 0 ? "auto" : nz(p.encryption);
                user.put("security", cipher);
            } else {
                // VLESS encryption is fixed to "none" by the protocol itself.
                user.put("encryption", "none");
                if (nz(p.flow).length() > 0) user.put("flow", nz(p.flow));
            }
            server.put("users", new JSONArray().put(user));
            settings.put("vnext", new JSONArray().put(server));
        } else {
            server.put("password", nz(p.secret));
            server.put("level", p.level);
            if (nz(p.email).length() > 0) server.put("email", nz(p.email));
            if (V2RayProfile.PROTOCOL_TROJAN.equals(proto)) {
                if (nz(p.flow).length() > 0) server.put("flow", nz(p.flow));
            }
            if (V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(proto)) {
                server.put("method", nz(p.encryption).length() > 0
                        ? nz(p.encryption) : "chacha20-ietf-poly1305");
                if (p.uot) server.put("uot", true);
            }
            settings.put("servers", new JSONArray().put(server));
        }
        ob.put("settings", settings);

        // ---- streamSettings per transport + security ---------------------
        JSONObject stream = new JSONObject();
        ob.put("streamSettings", stream);
        stream.put("network", p.network);
        stream.put("security", p.security);

        if ("tls".equals(p.security)) {
            JSONObject tls = new JSONObject();
            tls.put("serverName", effectiveSni(p));
            if (p.allowInsecure) tls.put("allowInsecure", true);
            JSONArray alpn = csvToArray(p.alpn);
            if (alpn.length() > 0) tls.put("alpn", alpn);
            if (nz(p.fingerprint).length() > 0) tls.put("fingerprint", nz(p.fingerprint));
            stream.put("tlsSettings", tls);
        } else if ("reality".equals(p.security)) {
            JSONObject reality = new JSONObject();
            reality.put("serverName", effectiveSni(p));
            reality.put("fingerprint", nz(p.fingerprint).length() > 0
                    ? nz(p.fingerprint) : "chrome");
            reality.put("publicKey", nz(p.pbk));
            if (nz(p.sid).length() > 0) reality.put("shortId", nz(p.sid));
            if (nz(p.spx).length() > 0) reality.put("spiderX", nz(p.spx));
            stream.put("realitySettings", reality);
        }

        String path = nz(p.wsPath);
        String host = nz(p.wsHost);
        switch (p.network) {
            case "ws": {
                JSONObject ws = new JSONObject();
                ws.put("path", path.length() > 0 ? path : "/");
                if (host.length() > 0) {
                    // New Xray format (independent "host" field; the legacy
                    // headers.Host form is deprecated and slated for removal).
                    ws.put("host", host);
                }
                if (p.maxEarlyData > 0) ws.put("maxEarlyData", p.maxEarlyData);
                stream.put("wsSettings", ws);
                break;
            }
            case "httpupgrade": {
                JSONObject hu = new JSONObject();
                hu.put("path", path.length() > 0 ? path : "/");
                if (host.length() > 0) hu.put("host", host);
                stream.put("httpupgradeSettings", hu);
                break;
            }
            case "grpc": {
                JSONObject grpc = new JSONObject();
                grpc.put("serviceName", nz(p.grpcService));
                if ("multi".equals(nz(p.grpcMode))) grpc.put("multiMode", true);
                if (nz(p.grpcAuthority).length() > 0) {
                    grpc.put("authority", nz(p.grpcAuthority));
                }
                stream.put("grpcSettings", grpc);
                break;
            }
            case "kcp": {
                JSONObject kcp = new JSONObject();
                if (nz(p.kcpSeed).length() > 0) kcp.put("seed", nz(p.kcpSeed));
                if (nz(p.kcpHeader).length() > 0 && !"none".equals(nz(p.kcpHeader))) {
                    kcp.put("header", new JSONObject().put("type", nz(p.kcpHeader)));
                }
                stream.put("kcpSettings", kcp);
                break;
            }
            case "h2": {
                JSONObject h2 = new JSONObject();
                h2.put("path", path.length() > 0 ? path : "/");
                JSONArray hosts = csvToArray(host);
                if (hosts.length() > 0) h2.put("host", hosts);
                stream.put("httpSettings", h2);
                break;
            }
            case "xhttp": {
                JSONObject xhttp = new JSONObject();
                xhttp.put("path", path.length() > 0 ? path : "/");
                if (host.length() > 0) xhttp.put("host", host);
                if (nz(p.xhttpMode).length() > 0) xhttp.put("mode", nz(p.xhttpMode));
                if (nz(p.xhttpExtra).length() > 0) {
                    try {
                        xhttp.put("extra", new JSONObject(nz(p.xhttpExtra)));
                    } catch (Exception ignored) {
                        // bad "extra" JSON from a link is dropped rather than breaking the config
                    }
                }
                stream.put("xhttpSettings", xhttp);
                break;
            }
            default: {
                // tcp
                if ("http".equals(nz(p.tcpHeaderType))) {
                    JSONObject request = new JSONObject();
                    JSONArray reqPath = new JSONArray();
                    reqPath.put(nz(p.tcpPath).length() > 0 ? nz(p.tcpPath) : "/");
                    request.put("path", reqPath);
                    JSONArray hosts = csvToArray(p.tcpHosts);
                    if (hosts.length() > 0) {
                        request.put("headers", new JSONObject().put("Host", hosts));
                    }
                    JSONObject header = new JSONObject();
                    header.put("type", "http");
                    header.put("request", request);
                    stream.put("tcpSettings", new JSONObject().put("header", header));
                }
                break;
            }
        }

        // ---- mux ---------------------------------------------------------
        JSONObject mux = new JSONObject();
        mux.put("enabled", p.muxEnabled);
        mux.put("concurrency", p.muxConcurrency > 0 ? p.muxConcurrency : 8);
        ob.put("mux", mux);

        // ---- fragment chain / dialerProxy ------------------------------
        // Xray v26 REMOVED outbound.proxySettings ("migrated to
        // streamSettings.sockopt.dialerProxy") — use the documented pattern:
        // main outbound dials through the fragment freedom outbound via
        // sockopt.dialerProxy; the fragment outbound is appended last, so the
        // main outbound stays the default route.
        ob.remove("proxySettings");
        JSONObject sockopt = stream.optJSONObject("sockopt");
        JSONArray outbounds = root.optJSONArray("outbounds");
        if (outbounds == null) {
            outbounds = new JSONArray();
            root.put("outbounds", outbounds);
        }
        removeTagged(outbounds, "fragment-out");
        if (sockopt != null && sockopt.optString("dialerProxy", "").length() > 0) {
            stream.remove("sockopt");
        }
        if (p.fragmentEnabled) {
            JSONObject fragSettings = new JSONObject();
            JSONObject fragment = new JSONObject();
            fragment.put("packets", nz(p.fragmentPackets).length() > 0
                    ? nz(p.fragmentPackets) : "tlshello");
            fragment.put("length", nz(p.fragmentLength).length() > 0
                    ? nz(p.fragmentLength) : "100-200");
            fragment.put("interval", nz(p.fragmentInterval).length() > 0
                    ? nz(p.fragmentInterval) : "10-20");
            fragSettings.put("fragment", fragment);
            JSONObject fragOb = new JSONObject();
            fragOb.put("protocol", "freedom");
            fragOb.put("tag", "fragment-out");
            fragOb.put("settings", fragSettings);
            outbounds.put(fragOb);
            sockopt = new JSONObject();
            // dialerProxy takes the TAG of the outbound to dial through.
            sockopt.put("dialerProxy", "fragment-out");
            stream.put("sockopt", sockopt);
        }

        // ---- sniffing on the local inbounds ------------------------------
        JSONArray inbounds = root.optJSONArray("inbounds");
        if (inbounds != null) {
            for (int i = 0; i < inbounds.length(); i++) {
                JSONObject in = inbounds.optJSONObject(i);
                if (in == null) continue;
                if (p.sniffingEnabled) {
                    JSONObject sniffing = new JSONObject();
                    sniffing.put("enabled", true);
                    JSONArray dest = csvToArray(p.sniffingProtos);
                    if (dest.length() == 0) dest = new JSONArray()
                            .put("http").put("tls");
                    sniffing.put("destOverride", dest);
                    in.put("sniffing", sniffing);
                } else {
                    in.remove("sniffing");
                }
            }
        }

        // ---- DNS ---------------------------------------------------------
        if (nz(p.dnsServers).length() > 0) {
            JSONArray dnsList = new JSONArray();
            for (String s : splitCsv(p.dnsServers)) dnsList.put(s);
            root.put("dns", new JSONObject().put("servers", dnsList));
        } else {
            root.remove("dns");
        }

        // ---- Bypass LAN -> routing rule + direct outbound ----------------
        // ACE: explicit CIDR list (see BYPASS_LAN_CIDRS) — never emits
        // "geoip:private". Also adds the freedom "direct" outbound and tags
        // the main outbound "proxy".
        removeTagged(outbounds, "direct");
        JSONObject routing = root.optJSONObject("routing");
        JSONArray rules = null;
        if (routing != null) {
            rules = routing.optJSONArray("rules");
            if (rules != null && rules.length() == 0) routing.remove("rules");
        }
        if (p.bypassLan) {
            // the main outbound is the proxy side of the direct/proxy split
            ob.put("tag", "proxy");
            JSONObject direct = new JSONObject();
            direct.put("protocol", "freedom");
            direct.put("tag", "direct");
            outbounds.put(direct);
            if (routing == null) {
                routing = new JSONObject();
                root.put("routing", routing);
            }
            rules = routing.optJSONArray("rules");
            if (rules == null) {
                rules = new JSONArray();
                routing.put("rules", rules);
            }
            // replace any legacy geoip:private / older CIDR emission of ours
            // with the current list (re-saving is idempotent)
            for (int i = rules.length() - 1; i >= 0; i--) {
                JSONObject r = rules.optJSONObject(i);
                if (r == null || !"direct".equals(r.optString("outboundTag"))) {
                    continue;
                }
                JSONArray ips = r.optJSONArray("ip");
                if (ips == null || ips.length() == 0) continue;
                String first = ips.optString(0, "");
                if ("geoip:private".equals(first) || BYPASS_LAN_CIDRS[0].equals(first)) {
                    rules.remove(i);
                }
            }
            JSONArray cidrs = new JSONArray();
            for (String cidr : BYPASS_LAN_CIDRS) cidrs.put(cidr);
            rules.put(new JSONObject()
                    .put("type", "field")
                    .put("ip", cidrs)
                    .put("outboundTag", "direct"));
        } else if (routing != null) {
            // keep user routing rules, but drop our direct outbound if unused
            rules = routing.optJSONArray("rules");
            boolean usedByOthers = false;
            if (rules != null) {
                for (int i = 0; i < rules.length(); i++) {
                    JSONObject r = rules.optJSONObject(i);
                    if (r != null && "direct".equals(r.optString("outboundTag"))) {
                        usedByOthers = true;
                        break;
                    }
                }
            }
            if (!usedByOthers && rules != null && rules.length() == 0) {
                root.remove("routing");
            }
        }

        // ---- log ---------------------------------------------------------
        String level = nz(p.logLevel).length() > 0 ? nz(p.logLevel) : "warning";
        JSONObject log = new JSONObject();
        log.put("loglevel", level);
        root.put("log", log);

        p.configJson = root.toString();
    }

    /**
     * SNI actually sent in the TLS handshake. Like v2rayNG: the SNI field wins,
     * otherwise the Host header (ws/httpupgrade/xhttp), otherwise the address.
     * Accounts with a bug-host/IP address and the real domain in Host used to get
     * SNI = address (an IP), so the server's certificate never matched.
     */
    private static String effectiveSni(V2RayProfile p) {
        if (nz(p.sni).length() > 0) return nz(p.sni);
        boolean hostTransport = "ws".equals(p.network) || "httpupgrade".equals(p.network)
                || "xhttp".equals(p.network);
        if (hostTransport && nz(p.wsHost).length() > 0) {
            String h = nz(p.wsHost);
            int comma = h.indexOf(',');
            return comma > 0 ? h.substring(0, comma).trim() : h;
        }
        if ("grpc".equals(p.network) && nz(p.grpcAuthority).length() > 0) {
            return nz(p.grpcAuthority);
        }
        return nz(p.address);
    }

    private static JSONArray csvToArray(String csv) throws JSONException {
        JSONArray arr = new JSONArray();
        for (String s : splitCsv(csv)) arr.put(s);
        return arr;
    }

    private static List<String> splitCsv(String csv) {
        List<String> out = new ArrayList<>();
        if (csv == null) return out;
        for (String s : csv.split("[,\\n]")) {
            s = s.trim();
            if (s.length() > 0) out.add(s);
        }
        return out;
    }

    private static void removeTagged(JSONArray outbounds, String tag)
            throws JSONException {
        for (int i = outbounds.length() - 1; i >= 0; i--) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob != null && tag.equals(ob.optString("tag", ""))) {
                outbounds.remove(i);
            }
        }
    }

    // ------------------------------------------------------------------
    // JSON -> Form (complete parser)
    // ------------------------------------------------------------------

    /** Reads the config's main outbound + blocks back into the Form fields. */
    public static void readForm(JSONObject root, V2RayProfile p) {
        JSONObject ob = mainOutbound(root);
        if (ob == null) return;
        String proto = ob.optString("protocol", p.protocol);
        if (isSupportedProtocol(proto)) p.protocol = proto;

        JSONObject settings = ob.optJSONObject("settings");
        if (settings != null) {
            JSONObject server = null;
            if (V2RayProfile.PROTOCOL_VLESS.equals(proto)
                    || V2RayProfile.PROTOCOL_VMESS.equals(proto)) {
                JSONArray vnext = settings.optJSONArray("vnext");
                server = vnext != null && vnext.length() > 0 ? vnext.optJSONObject(0) : null;
                if (server != null) {
                    JSONArray users = server.optJSONArray("users");
                    JSONObject user = users != null && users.length() > 0
                            ? users.optJSONObject(0) : null;
                    if (user != null) {
                        p.secret = user.optString("id", p.secret);
                        p.level = user.optInt("level", p.level);
                        if (V2RayProfile.PROTOCOL_VMESS.equals(proto)) {
                            p.alterId = user.optInt("alterId", p.alterId);
                            p.encryption = user.optString("security", "auto");
                        } else {
                            p.flow = user.optString("flow", "");
                        }
                    }
                }
            } else {
                JSONArray servers = settings.optJSONArray("servers");
                server = servers != null && servers.length() > 0
                        ? servers.optJSONObject(0) : null;
                if (server != null) {
                    p.secret = server.optString("password", p.secret);
                    p.level = server.optInt("level", p.level);
                    p.email = server.optString("email", "");
                    if (V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(proto)) {
                        String method = server.optString("method", "");
                        if (method.length() > 0) p.encryption = method;
                        p.uot = server.optBoolean("uot", false);
                    } else if (V2RayProfile.PROTOCOL_TROJAN.equals(proto)) {
                        p.flow = server.optString("flow", "");
                    }
                }
            }
            if (server != null) {
                p.address = server.optString("address", p.address);
                p.port = server.optInt("port", p.port);
            }
        }

        JSONObject stream = ob.optJSONObject("streamSettings");
        if (stream != null) {
            p.network = stream.optString("network", p.network);
            p.security = stream.optString("security", p.security);
            JSONObject tls = stream.optJSONObject("tlsSettings");
            if (tls != null) {
                p.allowInsecure = tls.optBoolean("allowInsecure", false);
                p.sni = tls.optString("serverName", "");
                p.alpn = arrayToCsv(tls.optJSONArray("alpn"));
                p.fingerprint = tls.optString("fingerprint", "");
            }
            JSONObject reality = stream.optJSONObject("realitySettings");
            if (reality != null) {
                p.sni = reality.optString("serverName", p.sni);
                p.fingerprint = reality.optString("fingerprint", "chrome");
                p.pbk = reality.optString("publicKey", "");
                p.sid = reality.optString("shortId", "");
                p.spx = reality.optString("spiderX", "");
            }
            JSONObject ws = stream.optJSONObject("wsSettings");
            if (ws != null) {
                p.wsPath = ws.optString("path", "");
                JSONObject headers = ws.optJSONObject("headers");
                p.wsHost = headers != null ? headers.optString("Host", "") : "";
                if (p.wsHost.length() == 0) {
                    p.wsHost = ws.optString("host", ""); // new Xray format
                }
                p.maxEarlyData = ws.optInt("maxEarlyData", 0);
            }
            JSONObject hu = stream.optJSONObject("httpupgradeSettings");
            if (hu != null) {
                p.wsPath = hu.optString("path", "");
                p.wsHost = hu.optString("host", "");
            }
            JSONObject grpc = stream.optJSONObject("grpcSettings");
            if (grpc != null) {
                p.grpcService = grpc.optString("serviceName", "");
                p.grpcMode = grpc.optBoolean("multiMode", false) ? "multi" : "gun";
                p.grpcAuthority = grpc.optString("authority", "");
            }
            JSONObject kcp = stream.optJSONObject("kcpSettings");
            if (kcp != null) {
                p.kcpSeed = kcp.optString("seed", "");
                JSONObject khead = kcp.optJSONObject("header");
                p.kcpHeader = khead != null ? khead.optString("type", "none") : "none";
            }
            JSONObject h2 = stream.optJSONObject("httpSettings");
            if (h2 != null) {
                p.wsPath = h2.optString("path", "");
                p.wsHost = arrayToCsv(h2.optJSONArray("host"));
            }
            JSONObject xhttp = stream.optJSONObject("xhttpSettings");
            if (xhttp != null) {
                p.wsPath = xhttp.optString("path", "");
                p.wsHost = xhttp.optString("host", "");
                p.xhttpMode = xhttp.optString("mode", "");
                JSONObject xe = xhttp.optJSONObject("extra");
                p.xhttpExtra = xe == null ? "" : xe.toString();
            }
            JSONObject tcp = stream.optJSONObject("tcpSettings");
            if (tcp != null) {
                JSONObject header = tcp.optJSONObject("header");
                if (header != null && "http".equals(header.optString("type", "none"))) {
                    p.tcpHeaderType = "http";
                    JSONObject request = header.optJSONObject("request");
                    if (request != null) {
                        JSONArray reqPath = request.optJSONArray("path");
                        p.tcpPath = reqPath != null && reqPath.length() > 0
                                ? reqPath.optString(0) : "";
                        JSONObject reqHeaders = request.optJSONObject("headers");
                        p.tcpHosts = reqHeaders != null
                                ? arrayToCsv(reqHeaders.optJSONArray("Host")) : "";
                    }
                } else if (header != null) {
                    p.tcpHeaderType = header.optString("type", "none");
                }
            }
        }

        JSONObject mux = ob.optJSONObject("mux");
        if (mux != null) {
            p.muxEnabled = mux.optBoolean("enabled", false);
            p.muxConcurrency = mux.optInt("concurrency", 8);
        }

        // fragment: main outbound dials through the fragment-out freedom
        // outbound via sockopt.dialerProxy (Xray v26 removed proxySettings;
        // dialerProxy holds the TAG of the outbound to dial through).
        JSONObject sockopt = stream != null ? stream.optJSONObject("sockopt") : null;
        boolean dialerProxy = sockopt != null
                && sockopt.optString("dialerProxy", "").length() > 0;
        if (dialerProxy && findTagged(root, "fragment-out") != null) {
            p.fragmentEnabled = true;
            JSONObject fragOb = findTagged(root, "fragment-out");
            JSONObject fragment = fragOb.optJSONObject("settings") == null ? null
                    : fragOb.optJSONObject("settings").optJSONObject("fragment");
            if (fragment != null) {
                p.fragmentPackets = fragment.optString("packets", "tlshello");
                p.fragmentLength = fragment.optString("length", "100-200");
                p.fragmentInterval = fragment.optString("interval", "10-20");
            }
        } else {
            p.fragmentEnabled = false;
        }

        JSONArray inbounds = root.optJSONArray("inbounds");
        if (inbounds != null) {
            for (int i = 0; i < inbounds.length(); i++) {
                JSONObject in = inbounds.optJSONObject(i);
                if (in == null) continue;
                JSONObject sniffing = in.optJSONObject("sniffing");
                if (sniffing != null) {
                    p.sniffingEnabled = sniffing.optBoolean("enabled", false);
                    p.sniffingProtos = arrayToCsv(sniffing.optJSONArray("destOverride"));
                    break;
                }
            }
        }

        JSONObject dns = root.optJSONObject("dns");
        if (dns != null) {
            StringBuilder sb = new StringBuilder();
            JSONArray servers = dns.optJSONArray("servers");
            if (servers != null) {
                for (int i = 0; i < servers.length(); i++) {
                    String s = servers.optString(i, "").trim();
                    if (s.length() > 0) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(s);
                    }
                }
            }
            p.dnsServers = sb.toString();
        }

        // ACE: the switch matches our CIDR emission; legacy "geoip:private"
        // rules (older app versions / imported configs) are recognized too,
        // so re-saving with the switch on replaces them with the CIDR list.
        p.bypassLan = false;
        JSONObject routing = root.optJSONObject("routing");
        if (routing != null) {
            JSONArray rules = routing.optJSONArray("rules");
            if (rules != null) {
                for (int i = 0; i < rules.length(); i++) {
                    JSONObject r = rules.optJSONObject(i);
                    JSONArray ips = r == null ? null : r.optJSONArray("ip");
                    if (ips == null || ips.length() == 0
                            || !"direct".equals(r.optString("outboundTag"))) {
                        continue;
                    }
                    String first = ips.optString(0, "");
                    if ("geoip:private".equals(first)
                            || BYPASS_LAN_CIDRS[0].equals(first)) {
                        p.bypassLan = true;
                        break;
                    }
                }
            }
        }

        JSONObject log = root.optJSONObject("log");
        if (log != null) p.logLevel = log.optString("loglevel", "warning");

        p.configJson = root.toString();
    }

    private static String arrayToCsv(JSONArray arr) {
        if (arr == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "").trim();
            if (s.length() > 0) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(s);
            }
        }
        return sb.toString();
    }

    private static JSONObject findTagged(JSONObject root, String tag) {
        JSONArray outbounds = root.optJSONArray("outbounds");
        if (outbounds == null) return null;
        for (int i = 0; i < outbounds.length(); i++) {
            JSONObject ob = outbounds.optJSONObject(i);
            if (ob != null && tag.equals(ob.optString("tag", ""))) return ob;
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Runtime build
    // ------------------------------------------------------------------

    private static final String SOCKS_HOST_TOKEN = "$SOCKS5_LISTEN_HOST";
    private static final String SOCKS_PORT_TOKEN = "$SOCKS5_LISTEN_PORT";
    private static final String HTTP_HOST_TOKEN = "$HTTP_LISTEN_HOST";
    private static final String HTTP_PORT_TOKEN = "$HTTP_LISTEN_PORT";

    public static int findFreePort() {
        for (int attempt = 0; attempt < 20; attempt++) {
            try (ServerSocket s = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
                return s.getLocalPort();
            } catch (Exception ignored) {
            }
        }
        // Last resort range unlikely to clash with the SSH local port.
        return 23456 + (int) (Math.random() * 2000);
    }

    /**
     * Builds the runtime config handed to the Xray binary:
     *  1. substitute the $SOCKS5_LISTEN_* / $HTTP_LISTEN_* tokens (works for
     *     quoted "$TOKEN" values and legacy bare tokens alike) — ports always
     *     end up as JSON numbers;
     *  2. force the local socks + http inbounds onto the runtime ports;
     *  3. sanitize: strip every field Xray-core does not define (it rejects
     *     unknown JSON fields), per protocol section;
     *  4. wire the optional payload proxy relay in front of the main outbound;
     *  5. guarantee a usable log level for error classification (authored
     *     "none" is raised to "warning"; any explicit level is kept).
     *
     * @param relayPort 0 = no payload relay; otherwise the local relay port the
     *                  main outbound should connect through.
     */
    public static String buildRuntime(String configJson, int socksPort, int httpPort,
                                      int relayPort) throws InvalidConfigException {
        // 1. Substitution on the raw text: quoted tokens first so ports stay
        //    numbers, then legacy bare tokens (older profiles).
        String text = configJson == null ? "" : configJson;
        if (text.contains("$SOCKS5_LISTEN") || text.contains("$HTTP_LISTEN")) {
            text = text.replace("\"" + SOCKS_PORT_TOKEN + "\"", String.valueOf(socksPort))
                    .replace("\"" + HTTP_PORT_TOKEN + "\"", String.valueOf(httpPort))
                    .replace(SOCKS_HOST_TOKEN, "127.0.0.1")
                    .replace(SOCKS_PORT_TOKEN, String.valueOf(socksPort))
                    .replace(HTTP_HOST_TOKEN, "127.0.0.1")
                    .replace(HTTP_PORT_TOKEN, String.valueOf(httpPort));
        }

        JSONObject root = parseStrict(text);

        // 2. Guarantee usable local inbounds even for imported configs that
        //    hardcode their own ports.
        ensureSocksInbound(root, socksPort);
        ensureHttpInbound(root, httpPort);

        // 3b. ACE: Xray >= 26.2.6 rejects "allowInsecure" outright. Handle it
        //     BEFORE sanitizing (the sanitizer whitelists core-known fields
        //     and no longer allows this one): when the profile asked for it
        //     with a placeholder-style SNI (single label, e.g. the provider's
        //     "tunnel"), fall back to the outbound address so the server's
        //     real certificate can verify; then the field is dropped.
        stripAllowInsecure(root);

        // 3. Remove fields Xray-core does not know (it errors out on them).
        sanitizeForCore(root);

        // 4. Wire the optional payload proxy: the main outbound connects to the
        //    local relay instead of the real server; the relay performs the
        //    payload/CONNECT handshake and then pipes raw bytes. TLS (if any)
        //    still happens end-to-end inside the tunnel.
        if (relayPort > 0) {
            JSONObject ob = mainOutbound(root);
            if (ob != null) {
                try {
                    JSONObject stream = ob.optJSONObject("streamSettings");
                    if (stream != null
                            && "http".equals(nz(tcpHeaderTypeOf(stream)))) {
                        JSONObject tcp = stream.optJSONObject("tcpSettings");
                        JSONObject header = tcp == null ? null
                                : tcp.optJSONObject("header");
                        if (header != null) tcp.remove("header");
                    }
                    JSONObject settings = ob.optJSONObject("settings");
                    redirectServer(settings, "127.0.0.1", relayPort);
                } catch (Exception e) {
                    throw new InvalidConfigException("cannot wire payload relay: "
                            + e.getMessage());
                }
            }
        }

        // 5. Log level: keep the authored level; raise none/empty to warning.
        JSONObject log = root.optJSONObject("log");
        if (log == null) {
            log = new JSONObject();
            try {
                root.put("log", log);
            } catch (JSONException ignored) {
            }
        }
        try {
            String authored = log.optString("loglevel", "");
            log.put("loglevel", authored.length() == 0 || "none".equals(authored)
                    ? "warning" : authored);
        } catch (JSONException ignored) {
        }

        return root.toString();
    }

    private static String tcpHeaderTypeOf(JSONObject stream) {
        JSONObject tcp = stream.optJSONObject("tcpSettings");
        JSONObject header = tcp == null ? null : tcp.optJSONObject("header");
        return header == null ? "none" : header.optString("type", "none");
    }

    // ------------------------------------------------------------------
    // Core sanitizing (Xray-core rejects unknown JSON fields)
    // ------------------------------------------------------------------

    private static final Set<String> OUTBOUND_KEYS = setOf(
            "protocol", "settings", "streamSettings", "mux", "tag",
            "sendThrough"); // proxySettings removed in Xray v26 — stripped
    private static final Set<String> TROJAN_SERVER_KEYS = setOf(
            "address", "port", "password", "email", "level", "flow");
    private static final Set<String> SS_SERVER_KEYS = setOf(
            "address", "port", "method", "password", "email", "level",
            "plugin", "pluginOpts", "uot");
    private static final Set<String> VLESS_USER_KEYS = setOf(
            "id", "encryption", "flow", "level", "email");
    private static final Set<String> VMESS_USER_KEYS = setOf(
            "id", "alterId", "security", "level", "email");
    private static final Set<String> INBOUND_KEYS = setOf(
            "listen", "port", "protocol", "tag", "settings", "sniffing",
            "streamSettings", "allocate");
    private static final Set<String> STREAM_KEYS = setOf(
            "network", "security", "sockopt", "tcpSettings", "wsSettings",
            "grpcSettings", "tlsSettings", "realitySettings", "xhttpSettings",
            "httpupgradeSettings", "kcpSettings", "httpSettings",
            "splithttpSettings", "quicSettings");
    private static final Set<String> TLS_KEYS = setOf(
            "serverName", "alpn", "fingerprint",
            "disableSystemRoot", "enableSessionResumption",
            "pinnedPeerCertificateChainSha256",
            // names the bundled Xray 26.9.30 core really parses
            "pinnedPeerCertSha256", "verifyPeerCertByName", "echConfigList",
            "minVersion", "curvePreferences");
    // ACE: "allowInsecure" was REMOVED in Xray-core 26.2.6+ — the core refuses
    // to load any config that still carries it (it migrated to
    // pinnedPeerCertSha256 / verifyPeerCertByName). buildRuntime() strips it
    // below, so profiles authored with the old field still start.
    private static final Set<String> REALITY_KEYS = setOf(
            "serverName", "fingerprint", "publicKey", "shortId", "spiderX",
            "show");
    private static final Set<String> WS_KEYS = setOf(
            "path", "host", "headers", "maxEarlyData", "earlyDataHeaderName",
            "acceptProxyProtocol");
    private static final Set<String> GRPC_KEYS = setOf(
            "serviceName", "authority", "multiMode");
    private static final Set<String> TCP_KEYS = setOf(
            "header", "acceptProxyProtocol");
    private static final Set<String> TCP_HEADER_KEYS = setOf(
            "type", "request", "response");
    private static final Set<String> TCP_REQUEST_KEYS = setOf(
            "version", "method", "path", "headers");
    private static final Set<String> HTTPUPGRADE_KEYS = setOf(
            "path", "host", "acceptProxyProtocol");
    private static final Set<String> H2_KEYS = setOf(
            "path", "host");
    private static final Set<String> XHTTP_KEYS = setOf(
            "path", "host", "mode", "extra");
    private static final Set<String> KCP_KEYS = setOf(
            "mtu", "tti", "uplinkCapacity", "downlinkCapacity", "congestion",
            "readBufferSize", "writeBufferSize", "header", "seed");
    private static final Set<String> KCP_HEADER_KEYS = setOf("type");
    private static final Set<String> MUX_KEYS = setOf(
            "enabled", "concurrency");
    private static final Set<String> SNIFFING_KEYS = setOf(
            "enabled", "destOverride", "metadataOnly", "routeOnly");
    private static final Set<String> SOCKS_IN_KEYS = setOf(
            "auth", "udp", "userLevel", "accounts", "ip", "timeout");
    private static final Set<String> SOCKOPT_KEYS = setOf(
            "dialerProxy", "tcpFastOpen", "tcpKeepAliveIdle", "tcpMptcp",
            "mark", "tproxy", "domainStrategy");
    private static final Set<String> PROXY_KEYS = setOf("tag");
    private static final Set<String> FREEDOM_SETTINGS_KEYS = setOf(
            "domainStrategy", "redirect", "fragment");
    private static final Set<String> FRAGMENT_KEYS = setOf(
            "packets", "length", "interval");
    private static final Set<String> LOG_KEYS = setOf(
            "access", "error", "loglevel", "dnsLog");
    private static final Set<String> ROUTING_KEYS = setOf(
            "domainStrategy", "rules", "balancers", "domainMatcher");
    private static final Set<String> ROUTE_RULE_KEYS = setOf(
            "type", "domain", "ip", "port", "network", "source", "sourcePort",
            "user", "inboundTag", "protocol", "attrs", "header", "outboundTag",
            "balancerTag", "resolver");
    private static final Set<String> DNS_KEYS = setOf(
            "servers", "hosts", "clientIp", "tag", "queryStrategy",
            "disableCache", "disableFallback",
            "disableFallbackIfGeositeNotFound", "useSystemHosts");
    private static final Set<String> DNS_SERVER_KEYS = setOf(
            "address", "port", "domains", "expectIPs", "clientIp",
            "skipFallback");

    private static Set<String> setOf(String... keys) {
        return new HashSet<>(Arrays.asList(keys));
    }

    private static void keepOnly(JSONObject o, Set<String> keys)
            throws JSONException {
        Iterator<String> it = o.keys();
        List<String> drop = new ArrayList<>();
        while (it.hasNext()) {
            String k = it.next();
            if (!keys.contains(k)) drop.add(k);
        }
        for (String k : drop) o.remove(k);
    }

    /** Strips every field Xray-core does not define, per protocol section. */
    private static void sanitizeForCore(JSONObject root) throws InvalidConfigException {
        try {
            sanitizeTopLevel(root);
            // outbounds
            JSONArray outbounds = root.optJSONArray("outbounds");
            if (outbounds != null) {
                for (int i = 0; i < outbounds.length(); i++) {
                    JSONObject ob = outbounds.optJSONObject(i);
                    if (ob == null) continue;
                    keepOnly(ob, OUTBOUND_KEYS);
                    sanitizeOutbound(ob);
                }
            }
            // inbounds (socks/http locals + anything imported)
            JSONArray inbounds = root.optJSONArray("inbounds");
            if (inbounds != null) {
                for (int i = 0; i < inbounds.length(); i++) {
                    JSONObject in = inbounds.optJSONObject(i);
                    if (in == null) continue;
                    keepOnly(in, INBOUND_KEYS);
                    JSONObject st = in.optJSONObject("settings");
                    if (st != null && "socks".equals(in.optString("protocol", ""))) {
                        keepOnly(st, SOCKS_IN_KEYS);
                    }
                    sanitizeStream(in.optJSONObject("streamSettings"));
                    JSONObject sniffing = in.optJSONObject("sniffing");
                    if (sniffing != null) keepOnly(sniffing, SNIFFING_KEYS);
                }
            }
        } catch (JSONException e) {
            throw new InvalidConfigException("cannot sanitize configuration: "
                    + e.getMessage());
        }
    }

    private static void sanitizeTopLevel(JSONObject root) throws JSONException {
        JSONObject log = root.optJSONObject("log");
        if (log != null) keepOnly(log, LOG_KEYS);
        JSONObject routing = root.optJSONObject("routing");
        if (routing != null) {
            keepOnly(routing, ROUTING_KEYS);
            JSONArray rules = routing.optJSONArray("rules");
            if (rules != null) {
                for (int i = 0; i < rules.length(); i++) {
                    JSONObject r = rules.optJSONObject(i);
                    if (r != null) keepOnly(r, ROUTE_RULE_KEYS);
                }
            }
        }
        JSONObject dns = root.optJSONObject("dns");
        if (dns != null) {
            keepOnly(dns, DNS_KEYS);
            JSONArray servers = dns.optJSONArray("servers");
            if (servers != null) {
                for (int i = 0; i < servers.length(); i++) {
                    JSONObject s = servers.optJSONObject(i);
                    if (s != null) keepOnly(s, DNS_SERVER_KEYS);
                }
            }
        }
    }

    private static void sanitizeOutbound(JSONObject ob) throws JSONException {
        sanitizeOutboundSettings(ob);
        sanitizeStream(ob.optJSONObject("streamSettings"));
        JSONObject mux = ob.optJSONObject("mux");
        if (mux != null) keepOnly(mux, MUX_KEYS);
        JSONObject proxy = ob.optJSONObject("proxySettings");
        if (proxy != null) keepOnly(proxy, PROXY_KEYS);
        // freedom outbound (fragment / direct)
        if ("freedom".equals(ob.optString("protocol", ""))) {
            JSONObject settings = ob.optJSONObject("settings");
            if (settings != null) {
                keepOnly(settings, FREEDOM_SETTINGS_KEYS);
                JSONObject fragment = settings.optJSONObject("fragment");
                if (fragment != null) keepOnly(fragment, FRAGMENT_KEYS);
            }
        }
    }

    private static void sanitizeOutboundSettings(JSONObject ob) throws JSONException {
        String proto = ob.optString("protocol", "");
        JSONObject settings = ob.optJSONObject("settings");
        if (settings == null) return;
        if (V2RayProfile.PROTOCOL_TROJAN.equals(proto)
                || V2RayProfile.PROTOCOL_SHADOWSOCKS.equals(proto)) {
            JSONArray servers = settings.optJSONArray("servers");
            if (servers != null) {
                for (int i = 0; i < servers.length(); i++) {
                    JSONObject s = servers.optJSONObject(i);
                    if (s != null) keepOnly(s,
                            V2RayProfile.PROTOCOL_TROJAN.equals(proto)
                                    ? TROJAN_SERVER_KEYS : SS_SERVER_KEYS);
                }
            }
        } else if (V2RayProfile.PROTOCOL_VLESS.equals(proto)
                || V2RayProfile.PROTOCOL_VMESS.equals(proto)) {
            JSONArray vnext = settings.optJSONArray("vnext");
            if (vnext != null) {
                for (int i = 0; i < vnext.length(); i++) {
                    JSONObject s = vnext.optJSONObject(i);
                    if (s == null) continue;
                    keepOnly(s, setOf("address", "port", "users"));
                    JSONArray users = s.optJSONArray("users");
                    if (users != null) {
                        for (int u = 0; u < users.length(); u++) {
                            JSONObject usr = users.optJSONObject(u);
                            if (usr != null) keepOnly(usr,
                                    V2RayProfile.PROTOCOL_VLESS.equals(proto)
                                            ? VLESS_USER_KEYS : VMESS_USER_KEYS);
                        }
                    }
                }
            }
        }
    }

    private static void sanitizeStream(JSONObject stream) throws JSONException {
        if (stream == null) return;
        keepOnly(stream, STREAM_KEYS);
        JSONObject sockopt = stream.optJSONObject("sockopt");
        if (sockopt != null) keepOnly(sockopt, SOCKOPT_KEYS);
        JSONObject tls = stream.optJSONObject("tlsSettings");
        if (tls != null) keepOnly(tls, TLS_KEYS);
        JSONObject reality = stream.optJSONObject("realitySettings");
        if (reality != null) keepOnly(reality, REALITY_KEYS);
        JSONObject ws = stream.optJSONObject("wsSettings");
        if (ws != null) keepOnly(ws, WS_KEYS);
        JSONObject grpc = stream.optJSONObject("grpcSettings");
        if (grpc != null) keepOnly(grpc, GRPC_KEYS);
        JSONObject httpupgrade = stream.optJSONObject("httpupgradeSettings");
        if (httpupgrade != null) keepOnly(httpupgrade, HTTPUPGRADE_KEYS);
        JSONObject h2 = stream.optJSONObject("httpSettings");
        if (h2 != null) keepOnly(h2, H2_KEYS);
        JSONObject xhttp = stream.optJSONObject("xhttpSettings");
        if (xhttp != null) keepOnly(xhttp, XHTTP_KEYS);
        JSONObject kcp = stream.optJSONObject("kcpSettings");
        if (kcp != null) {
            keepOnly(kcp, KCP_KEYS);
            JSONObject khead = kcp.optJSONObject("header");
            if (khead != null) keepOnly(khead, KCP_HEADER_KEYS);
        }
        JSONObject tcp = stream.optJSONObject("tcpSettings");
        if (tcp != null) {
            keepOnly(tcp, TCP_KEYS);
            JSONObject header = tcp.optJSONObject("header");
            if (header != null) {
                keepOnly(header, TCP_HEADER_KEYS);
                sanitizeHttpHeaderPart(header.optJSONObject("request"));
                sanitizeHttpHeaderPart(header.optJSONObject("response"));
            }
        }
    }

    private static void sanitizeHttpHeaderPart(JSONObject part) throws JSONException {
        if (part == null) return;
        keepOnly(part, TCP_REQUEST_KEYS);
        // headers value is a map[string][]string — left untouched.
    }

    /**
     * ACE: fixes TLS serverNames that cannot work with Xray >= 26.2.6:
     *  - "allowInsecure" is removed from every tlsSettings/realitySettings
     *    (the core refuses configs that carry it — the feature moved to
     *    pinnedPeerCertSha256 / verifyPeerCertByName);
     *  - a single-label serverName (no dot, e.g. provider placeholders such
     *    as "tunnel") can never match a CA-issued certificate and, with
     *    allowInsecure gone, can never verify — it falls back to the outbound
     *    address, whose domain usually matches the real certificate.
     */
    private static void stripAllowInsecure(JSONObject root) {
        try {
            JSONArray outbounds = root.optJSONArray("outbounds");
            if (outbounds == null) return;
            for (int i = 0; i < outbounds.length(); i++) {
                JSONObject ob = outbounds.optJSONObject(i);
                if (ob == null) continue;
                JSONObject stream = ob.optJSONObject("streamSettings");
                if (stream == null) continue;
                String addr = null;
                JSONObject settings = ob.optJSONObject("settings");
                if (settings != null) {
                    JSONArray vnext = settings.optJSONArray("vnext");
                    if (vnext != null && vnext.length() > 0) {
                        addr = vnext.optJSONObject(0).optString("address", null);
                    } else {
                        JSONArray servers = settings.optJSONArray("servers");
                        if (servers != null && servers.length() > 0) {
                            addr = servers.optJSONObject(0).optString("address", null);
                        }
                    }
                }
                for (String key : new String[]{"tlsSettings", "realitySettings"}) {
                    JSONObject sec = stream.optJSONObject(key);
                    if (sec == null) continue;
                    sec.remove("allowInsecure");
                    String sni = sec.optString("serverName", "");
                    // Only a placeholder SNI ("tunnel") is replaced. A real SNI - e.g. a
                    // bug host - must be kept: overwriting it with the address broke every
                    // account that ticked "allow insecure", because the server then got
                    // the wrong name in the TLS handshake.
                    boolean singleLabel = sni.length() > 0 && sni.indexOf('.') < 0;
                    if (singleLabel && addr != null && addr.length() > 0) {
                        sec.put("serverName", addr);
                    }
                    // Custom SNI (bug host) != the name on the server's certificate.
                    // Old cores accepted that with allowInsecure; this core does not, so
                    // tell it which name to check the certificate against instead:
                    // the real host the server answers to (Host header / authority /
                    // address). Without this every custom-SNI account fails TLS.
                    if ("tlsSettings".equals(key) && !sec.has("verifyPeerCertByName")
                            && !sec.has("pinnedPeerCertSha256")) {
                        String finalSni = sec.optString("serverName", "");
                        String certName = realHostOf(stream, addr);
                        if (finalSni.length() > 0 && certName.length() > 0
                                && !finalSni.equalsIgnoreCase(certName)
                                && !isIpLiteral(certName)) {
                            sec.put("verifyPeerCertByName", certName);
                        }
                    }
                }
            }
        } catch (JSONException ignored) {
        }
    }

    /** The domain the server's certificate is issued for: transport Host first, then address. */
    private static String realHostOf(JSONObject stream, String addr) {
        String h = "";
        for (String k : new String[]{"wsSettings", "httpupgradeSettings", "xhttpSettings"}) {
            JSONObject t = stream.optJSONObject(k);
            if (t == null) continue;
            h = t.optString("host", "");
            if (h.length() == 0) {
                JSONObject hd = t.optJSONObject("headers");
                if (hd != null) h = hd.optString("Host", hd.optString("host", ""));
            }
            if (h.length() > 0) break;
        }
        if (h.length() == 0) {
            JSONObject g = stream.optJSONObject("grpcSettings");
            if (g != null) h = g.optString("authority", "");
        }
        if (h.length() == 0 && addr != null) h = addr;
        int comma = h.indexOf(',');
        if (comma > 0) h = h.substring(0, comma);
        return h.trim();
    }

    private static boolean isIpLiteral(String h) {
        return h.indexOf(':') >= 0 || h.matches("\\d{1,3}(\\.\\d{1,3}){3}");
    }

    /** Forces the local http inbound onto the runtime port (or removes it). */
    private static void ensureHttpInbound(JSONObject root, int httpPort) {
        try {
            if (httpPort <= 0) return;
            JSONArray inbounds = root.optJSONArray("inbounds");
            if (inbounds == null) return;
            for (int i = 0; i < inbounds.length(); i++) {
                JSONObject in = inbounds.optJSONObject(i);
                if (in != null && "http".equals(in.optString("protocol", ""))) {
                    in.put("listen", "127.0.0.1");
                    in.put("port", httpPort);
                    return;
                }
            }
        } catch (JSONException ignored) {
        }
    }

    private static void redirectServer(JSONObject settings, String host, int port) {
        if (settings == null) return;
        JSONObject server = null;
        JSONArray vnext = settings.optJSONArray("vnext");
        if (vnext != null && vnext.length() > 0) {
            server = vnext.optJSONObject(0);
        } else {
            JSONArray servers = settings.optJSONArray("servers");
            if (servers != null && servers.length() > 0) {
                server = servers.optJSONObject(0);
            }
        }
        if (server != null) {
            try {
                server.put("address", host);
                server.put("port", port);
            } catch (JSONException ignored) {
            }
        }
    }

    private static void ensureSocksInbound(JSONObject root, int socksPort) {
        try {
            JSONArray inbounds = root.optJSONArray("inbounds");
            if (inbounds == null) {
                inbounds = new JSONArray();
                root.put("inbounds", inbounds);
            }
            JSONObject socks = null;
            for (int i = 0; i < inbounds.length(); i++) {
                JSONObject in = inbounds.optJSONObject(i);
                if (in != null && "socks".equals(in.optString("protocol", ""))) {
                    socks = in;
                    break;
                }
            }
            if (socks == null) {
                socks = new JSONObject();
                socks.put("listen", "127.0.0.1");
                socks.put("port", socksPort);
                socks.put("protocol", "socks");
                JSONObject st = new JSONObject();
                st.put("auth", "noauth");
                st.put("udp", true);
                st.put("userLevel", 8);
                socks.put("settings", st);
                inbounds.put(socks);
            } else {
                socks.put("listen", "127.0.0.1");
                socks.put("port", socksPort);
                JSONObject st = socks.optJSONObject("settings");
                if (st == null) {
                    st = new JSONObject();
                    socks.put("settings", st);
                }
                st.put("auth", "noauth");
                st.put("udp", true);
            }
        } catch (JSONException ignored) {
        }
    }
}
