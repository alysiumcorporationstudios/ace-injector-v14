package com.nusantara.mdevz.v2ray;

import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Imports and exports standard share links:
 *
 *   trojan://password@host:port?type=&security=&sni=&fp=&alpn=&pbk=&sid=&spx=
 *          &flow=&headerType=&allowInsecure=...#name
 *   vless://uuid@host:port?...same query keys...#name
 *   vmess://base64(json with add/port/id/aid/scy/net/host/path/tls/sni/alpn/fp/type)
 *   ss://base64(method:password)@host:port#name   (SIP002)
 *   ss://base64(method:password@host:port)        (legacy form)
 *
 * Rules (per spec):
 *  - the part after '#' is the profile NAME (vmess: "ps"/"remark" field);
 *  - in vmess links, any text after '#' INSIDE the "path" value is a comment
 *    and is ignored — the real path only;
 *  - exported links use the same formats; links are never logged or toasted.
 *
 * Imported profiles keep the full Xray JSON config (template + parsed fields)
 * so they round-trip through the editor's Form and JSON tabs.
 */
public final class V2RayLinkImporter {

    private V2RayLinkImporter() {}

    public static class LinkException extends Exception {
        public LinkException(String msg) { super(msg); }
    }

    /** Detects a share link of any supported protocol; null if not a link. */
    public static String protocolOf(String text) {
        if (text == null) return null;
        String t = text.trim().toLowerCase(Locale.US);
        if (t.startsWith("trojan://")) return V2RayProfile.PROTOCOL_TROJAN;
        if (t.startsWith("vless://")) return V2RayProfile.PROTOCOL_VLESS;
        if (t.startsWith("vmess://")) return V2RayProfile.PROTOCOL_VMESS;
        if (t.startsWith("ss://")) return V2RayProfile.PROTOCOL_SHADOWSOCKS;
        return null;
    }

    /** Parses any supported share link into a profile (incl. configJson). */
    public static V2RayProfile parse(String link) throws LinkException {
        if (link != null) {
            link = link.trim();
            int nl = link.indexOf('\n'); // only the first link of a multi-line paste
            if (nl > 0) link = link.substring(0, nl).trim();
        }
        String proto = protocolOf(link);
        if (proto == null) {
            throw new LinkException(
                    "not a trojan://, vless://, vmess:// or ss:// link");
        }
        // ACE: try the copied v2rayNG parsers first (import parity with the
        // runtime's own link handling); fall back to this importer when the
        // upstream parser cannot handle the link.
        V2RayProfile viaUpstream =
                com.nusantara.injector.v2ray.AceUpstreamLinkParser.parse(link);
        if (viaUpstream != null) {
            com.nusantara.mdevz.v2ray.V2RayLinkImporter.fillConfigFromProfile(viaUpstream);
            return viaUpstream;
        }
        try {
            switch (proto) {
                case V2RayProfile.PROTOCOL_TROJAN:
                case V2RayProfile.PROTOCOL_VLESS:
                    return parseUserInfoLink(link, proto);
                case V2RayProfile.PROTOCOL_VMESS:
                    return parseVmess(link);
                case V2RayProfile.PROTOCOL_SHADOWSOCKS:
                    return parseShadowsocks(link);
                default:
                    throw new LinkException("unsupported protocol");
            }
        } catch (LinkException le) {
            throw le;
        } catch (Exception e) {
            throw new LinkException("malformed " + proto + " link ("
                    + e.getClass().getSimpleName() + ")");
        }
    }

    /** Removes [ ] around an IPv6 literal (Xray wants the bare address). */
    public static String bareHost(String h) {
        if (h == null) return "";
        h = h.trim();
        if (h.length() > 2 && h.startsWith("[") && h.endsWith("]")) {
            return h.substring(1, h.length() - 1);
        }
        return h;
    }

    /** Finds every vmess/vless/trojan/ss share link inside pasted text. */
    public static java.util.List<String> extractLinks(String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null) return out;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)(vmess|vless|trojan|ss)://[^\\s\"'<>]+").matcher(text);
        while (m.find()) out.add(m.group());
        return out;
    }

    /** Turns a fetched subscription body (plain or base64) into share links. */
    public static java.util.List<String> linksFromSubscription(String body) {
        java.util.List<String> links = extractLinks(body);
        if (!links.isEmpty()) return links;
        String decoded = decodeBase64(body == null ? "" : body.replaceAll("\\s+", ""));
        return extractLinks(decoded);
    }

    // ------------------------------------------------------------------
    // vless:// and trojan://
    // ------------------------------------------------------------------

    private static V2RayProfile parseUserInfoLink(String link, String proto)
            throws LinkException {
        // scheme://userinfo@host:port?query#fragment
        int schemeEnd = link.indexOf("://") + 3;
        String rest = link.substring(schemeEnd);
        String fragment = "";
        int hash = rest.indexOf('#');
        if (hash >= 0) {
            fragment = rest.substring(hash + 1);
            rest = rest.substring(0, hash);
        }
        String query = "";
        int qmark = rest.indexOf('?');
        if (qmark >= 0) {
            query = rest.substring(qmark + 1);
            rest = rest.substring(0, qmark);
        }
        int at = rest.lastIndexOf('@');
        if (at < 0) throw new LinkException("missing user info");
        String userInfo = rest.substring(0, at);
        String hostPort = rest.substring(at + 1);

        String host;
        int port;
        int colon = hostPort.lastIndexOf(':');
        if (colon < 0) throw new LinkException("missing port");
        host = hostPort.substring(0, colon);
        String portStr = hostPort.substring(colon + 1);
        try {
            port = Integer.parseInt(portStr.trim());
        } catch (NumberFormatException nfe) {
            throw new LinkException("invalid port");
        }
        if (TextUtils.isEmpty(host) || port <= 0 || port > 65535) {
            throw new LinkException("invalid server address");
        }

        V2RayProfile p = new V2RayProfile();
        p.protocol = proto;
        p.address = bareHost(decode(host));
        p.port = port;
        p.secret = decode(userInfo);
        p.name = decode(fragment);

        // Query keys: type, security, sni, host, path, serviceName, mode, fp,
        // alpn, pbk, sid, spx, flow, encryption, headerType, allowInsecure.
        Map<String, String> q = parseQuery(query);
        String type = lower(q.get("type"));
        p.network = mapNetwork(type);
        String security = lower(q.get("security"));
        if ("reality".equals(security)) {
            p.security = "reality";
        } else if ("none".equals(security)) {
            p.security = "none";
        } else if (V2RayProfile.PROTOCOL_TROJAN.equals(proto)) {
            // trojan is TLS even when the link omits security=
            p.security = "tls";
        } else {
            p.security = security.length() == 0 ? "none" : "tls";
        }
        p.sni = firstNonEmpty(q.get("sni"), q.get("peer"));
        String hostQ = q.containsKey("host") ? q.get("host") : "";
        String pathQ = q.containsKey("path") ? q.get("path") : "";
        if ("grpc".equals(p.network)) {
            p.grpcService = firstNonEmpty(q.get("servicename"), q.get("path"));
            p.grpcMode = "multi".equals(lower(q.get("mode"))) ? "multi" : "gun";
        } else {
            p.wsHost = hostQ;
            p.wsPath = pathQ;
        }
        if ("tcp".equals(p.network)) {
            p.tcpHeaderType = "http".equals(lower(q.get("headertype"))) ? "http" : "none";
            if ("http".equals(p.tcpHeaderType)) {
                p.wsPath = pathQ; // request path lives in path= for tcp http too
                p.wsHost = hostQ;
            }
        }
        if ("xhttp".equals(p.network)) {
            p.xhttpMode = nz(q.get("mode"));
            p.xhttpExtra = nz(q.get("extra"));
        }
        p.fingerprint = nz(lower(q.get("fp")));
        p.alpn = nz(q.get("alpn"));
        p.pbk = nz(q.get("pbk"));
        p.sid = nz(q.get("sid"));
        p.spx = nz(q.get("spx"));
        if (V2RayProfile.PROTOCOL_VLESS.equals(proto)) {
            p.flow = nz(q.get("flow"));
            // vless encryption is protocol-fixed "none"; other values are
            // normalized (Xray accepts only none today).
        }
        p.allowInsecure = "1".equals(lower(q.get("allowinsecure")))
                || "true".equals(lower(q.get("allowinsecure")))
                || "1".equals(lower(q.get("insecure")));

        fillConfigFromProfile(p);
        return p;
    }

    private static String mapNetwork(String type) {
        if ("ws".equals(type)) return "ws";
        if ("grpc".equals(type)) return "grpc";
        if ("httpupgrade".equals(type)) return "httpupgrade";
        if ("kcp".equals(type)) return "kcp";
        if ("h2".equals(type) || "http".equals(type)) return "xhttp"; // h2 removed in Xray v26
        if ("xhttp".equals(type) || "splithttp".equals(type)) return "xhttp";
        return "tcp";
    }

    // ------------------------------------------------------------------
    // vmess:// base64 JSON
    // ------------------------------------------------------------------

    private static V2RayProfile parseVmess(String link) throws Exception {
        String b64 = link.substring("vmess://".length());
        String json = decodeBase64(b64);
        if (json.length() == 0) throw new LinkException("invalid vmess payload");
        JSONObject o = new JSONObject(json);
        V2RayProfile p = new V2RayProfile();
        p.protocol = V2RayProfile.PROTOCOL_VMESS;
        p.name = o.optString("ps", o.optString("remark", o.optString("remark2", "")));
        p.address = bareHost(o.optString("add", o.optString("address", "")));
        String portStr = o.optString("port", "443");
        try {
            p.port = Integer.parseInt(portStr.trim());
        } catch (NumberFormatException nfe) {
            p.port = 443;
        }
        p.secret = o.optString("id", o.optString("uuid", ""));
        p.alterId = parseIntSafe(o.optString("aid", o.optString("alterId", "0")), 0);
        p.encryption = nz(lower(o.optString("scy", "auto")));
        if (p.encryption.length() == 0) p.encryption = "auto";

        String net = lower(o.optString("net", o.optString("network", "tcp")));
        p.network = mapNetwork(net);
        String tls = lower(o.optString("tls", ""));
        p.security = ("tls".equals(tls) || "true".equals(tls)
                || "reality".equals(tls)) ? ("reality".equals(tls) ? "reality" : "tls")
                : "none";
        p.sni = o.optString("sni", "");
        p.fingerprint = nz(lower(o.optString("fp", "")));
        p.alpn = nz(o.optString("alpn", ""));
        String host = o.optString("host", "");
        String path = o.optString("path", "");
        // IGNORE any text after '#' in "path" — it is a comment, not the path.
        int hash = path.indexOf('#');
        if (hash >= 0) path = path.substring(0, hash);

        switch (p.network) {
            case "grpc":
                p.grpcService = firstNonEmpty(path, host);
                break;
            case "tcp":
                p.tcpHeaderType = "http".equals(lower(o.optString("type", "none")))
                        ? "http" : "none";
                p.wsPath = path;
                p.wsHost = host;
                break;
            default:
                p.wsPath = path;
                p.wsHost = host;
                break;
        }
        if (p.port <= 0 || p.port > 65535 || TextUtils.isEmpty(p.address)) {
            throw new LinkException("invalid vmess payload");
        }
        fillConfigFromProfile(p);
        return p;
    }

    // ------------------------------------------------------------------
    // ss:// (SIP002 + legacy base64)
    // ------------------------------------------------------------------

    private static V2RayProfile parseShadowsocks(String link) throws LinkException {
        String rest = link.substring("ss://".length());
        String fragment = "";
        int hash = rest.indexOf('#');
        if (hash >= 0) {
            fragment = rest.substring(hash + 1);
            rest = rest.substring(0, hash);
        }
        // SIP002 query may carry plugin=/uot= — we do not support ss plugins.
        String query = "";
        int qmark = rest.indexOf('?');
        if (qmark >= 0) {
            query = rest.substring(qmark + 1);
            rest = rest.substring(0, qmark);
        }

        String method;
        String password;
        String host;
        int port;

        int at = rest.lastIndexOf('@');
        if (at >= 0) {
            // SIP002: base64(method:password)@host:port (userinfo may also be plain)
            String userInfo = rest.substring(0, at);
            String hostPort = rest.substring(at + 1);
            String decoded = userInfo.contains(":") ? decode(userInfo) : decodeBase64(userInfo);
            if (decoded.length() == 0) decoded = decode(userInfo);
            int colon = decoded.indexOf(':');
            if (colon < 0) throw new LinkException("missing method in ss link");
            method = decoded.substring(0, colon);
            password = decoded.substring(colon + 1);
            int pcolon = hostPort.lastIndexOf(':');
            if (pcolon < 0) throw new LinkException("missing port");
            host = decode(hostPort.substring(0, pcolon));
            try {
                port = Integer.parseInt(hostPort.substring(pcolon + 1).trim());
            } catch (NumberFormatException nfe) {
                throw new LinkException("invalid port");
            }
        } else {
            // legacy: base64(method:password@host:port)
            String decoded = decodeBase64(rest);
            int at2 = decoded.lastIndexOf('@');
            if (at2 < 0) throw new LinkException("malformed ss link");
            String userInfo = decoded.substring(0, at2);
            String hostPort = decoded.substring(at2 + 1);
            int colon = userInfo.indexOf(':');
            if (colon < 0) throw new LinkException("missing method in ss link");
            method = userInfo.substring(0, colon);
            password = userInfo.substring(colon + 1);
            int pcolon = hostPort.lastIndexOf(':');
            if (pcolon < 0) throw new LinkException("missing port");
            host = hostPort.substring(0, pcolon);
            try {
                port = Integer.parseInt(hostPort.substring(pcolon + 1).trim());
            } catch (NumberFormatException nfe) {
                throw new LinkException("invalid port");
            }
        }

        if (TextUtils.isEmpty(host) || port <= 0 || port > 65535
                || TextUtils.isEmpty(method)) {
            throw new LinkException("invalid ss link");
        }

        V2RayProfile p = new V2RayProfile();
        p.protocol = V2RayProfile.PROTOCOL_SHADOWSOCKS;
        p.name = decode(fragment);
        p.address = bareHost(host);
        p.port = port;
        p.secret = password;
        p.encryption = method;
        p.network = "tcp";
        p.security = "none";
        Map<String, String> q = parseQuery(query);
        if ("1".equals(lower(q.get("uot")))) p.uot = true;
        fillConfigFromProfile(p);
        return p;
    }

    // ------------------------------------------------------------------
    // Export (same formats; never logged, never toasted)
    // ------------------------------------------------------------------

    /** Builds a standard share link for the profile (no secrets logged). */
    public static String toShareLink(V2RayProfile p) {
        StringBuilder sb = new StringBuilder();
        String name = encode(p.name == null ? "" : p.name);
        String hostPort = p.address + ":" + p.port;
        switch (p.protocol) {
            case V2RayProfile.PROTOCOL_TROJAN:
            case V2RayProfile.PROTOCOL_VLESS: {
                sb.append(V2RayProfile.PROTOCOL_VLESS.equals(p.protocol)
                        ? "vless://" : "trojan://");
                sb.append(encode(p.secret)).append("@").append(hostPort);
                sb.append("?security=").append(p.security);
                if (V2RayProfile.PROTOCOL_VLESS.equals(p.protocol)) {
                    sb.append("&encryption=none");
                }
                if (p.sni != null && p.sni.length() > 0) {
                    sb.append("&sni=").append(encode(p.sni));
                }
                sb.append("&type=").append(exportNetwork(p.network));
                if ("ws".equals(p.network) || "httpupgrade".equals(p.network)
                        || "h2".equals(p.network) || "xhttp".equals(p.network)) {
                    if (p.wsPath != null && p.wsPath.length() > 0) {
                        sb.append("&path=").append(encode(p.wsPath));
                    }
                    if (p.wsHost != null && p.wsHost.length() > 0) {
                        sb.append("&host=").append(encode(p.wsHost));
                    }
                    if ("xhttp".equals(p.network)) {
                        if (p.xhttpMode != null && p.xhttpMode.length() > 0) {
                            sb.append("&mode=").append(encode(p.xhttpMode));
                        }
                        if (p.xhttpExtra != null && p.xhttpExtra.length() > 0) {
                            sb.append("&extra=").append(encode(p.xhttpExtra));
                        }
                    }
                } else if ("grpc".equals(p.network)) {
                    if (p.grpcService != null && p.grpcService.length() > 0) {
                        sb.append("&serviceName=").append(encode(p.grpcService));
                    }
                    if ("multi".equals(p.grpcMode)) sb.append("&mode=multi");
                } else if ("tcp".equals(p.network) && "http".equals(p.tcpHeaderType)) {
                    sb.append("&headerType=http");
                    if (p.wsHost != null && p.wsHost.length() > 0) {
                        sb.append("&host=").append(encode(p.wsHost));
                    }
                    if (p.wsPath != null && p.wsPath.length() > 0) {
                        sb.append("&path=").append(encode(p.wsPath));
                    }
                } else if ("kcp".equals(p.network)) {
                    sb.append("&headerType=").append(encode(nz2(p.kcpHeader, "none")));
                    if (p.kcpSeed != null && p.kcpSeed.length() > 0) {
                        sb.append("&seed=").append(encode(p.kcpSeed));
                    }
                }
                if (p.flow != null && p.flow.length() > 0) {
                    sb.append("&flow=").append(encode(p.flow));
                }
                if (p.fingerprint != null && p.fingerprint.length() > 0) {
                    sb.append("&fp=").append(encode(p.fingerprint));
                }
                if (p.alpn != null && p.alpn.length() > 0) {
                    sb.append("&alpn=").append(encode(p.alpn));
                }
                if (p.pbk != null && p.pbk.length() > 0) {
                    sb.append("&pbk=").append(encode(p.pbk));
                }
                if (p.sid != null && p.sid.length() > 0) {
                    sb.append("&sid=").append(encode(p.sid));
                }
                if (p.spx != null && p.spx.length() > 0) {
                    sb.append("&spx=").append(encode(p.spx));
                }
                if (p.allowInsecure) sb.append("&allowInsecure=1");
                sb.append("#").append(name);
                break;
            }
            case V2RayProfile.PROTOCOL_VMESS: {
                try {
                    JSONObject o = new JSONObject();
                    o.put("v", "2");
                    o.put("ps", p.name);
                    o.put("add", p.address);
                    o.put("port", String.valueOf(p.port));
                    o.put("id", p.secret);
                    o.put("aid", String.valueOf(p.alterId));
                    o.put("scy", nz2(p.encryption, "auto"));
                    o.put("net", exportNetwork(p.network));
                    o.put("type", "tcp".equals(p.network)
                            ? nz2(p.tcpHeaderType, "none") : "none");
                    o.put("host", p.wsHost == null ? "" : p.wsHost);
                    o.put("path", "grpc".equals(p.network)
                            ? nz2(p.grpcService, "") : nz2(p.wsPath, ""));
                    o.put("tls", "tls".equals(p.security) ? "tls"
                            : ("reality".equals(p.security) ? "reality" : ""));
                    o.put("sni", p.sni == null ? "" : p.sni);
                    o.put("alpn", p.alpn == null ? "" : p.alpn);
                    o.put("fp", p.fingerprint == null ? "" : p.fingerprint);
                    sb.append("vmess://").append(base64NoPad(o.toString()));
                } catch (Exception ignored) {
                }
                break;
            }
            case V2RayProfile.PROTOCOL_SHADOWSOCKS: {
                String method = nz2(p.encryption, "chacha20-ietf-poly1305");
                String userInfo = base64NoPad(method + ":" + p.secret);
                sb.append("ss://").append(userInfo).append("@").append(hostPort);
                if (p.uot) sb.append("?uot=1");
                sb.append("#").append(name);
                break;
            }
            default:
                return "";
        }
        return sb.toString();
    }

    private static String exportNetwork(String network) {
        // h2 is spelled "http" in share links.
        return "h2".equals(network) ? "http" : nz2(network, "tcp");
    }

    // ------------------------------------------------------------------

    /** Rebuilds the full template-based config for the parsed Form fields. */
    public static void fillConfigFromProfile(V2RayProfile p) {
        try {
            org.json.JSONObject root =
                    new org.json.JSONObject(V2RayTemplates.forProtocol(p.protocol));
            V2RayConfigBuilder.applyForm(root, p);
        } catch (Exception ignored) {
        }
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        if (query == null || query.length() == 0) return map;
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            map.put(lower(pair.substring(0, eq)), decode(pair.substring(eq + 1)));
        }
        return map;
    }

    private static String decode(String s) {
        if (s == null) return "";
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }

    private static String encode(String s) {
        if (s == null) return "";
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }

    private static String base64NoPad(String s) {
        byte[] data = s.getBytes();
        String b64 = Base64.encodeToString(data, Base64.NO_WRAP | Base64.URL_SAFE);
        int end = b64.length();
        while (end > 0 && b64.charAt(end - 1) == '=') end--;
        return b64.substring(0, end);
    }

    private static String decodeBase64(String s) {
        if (s == null) return "";
        String t = s.trim().replace('-', '+').replace('_', '/');
        int pad = (4 - t.length() % 4) % 4;
        StringBuilder sb = new StringBuilder(t);
        for (int i = 0; i < pad; i++) sb.append('=');
        try {
            return new String(Base64.decode(sb.toString(), Base64.DEFAULT), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static int parseIntSafe(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static String nz2(String s, String def) {
        return nz(s).length() > 0 ? nz(s) : def;
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.US).trim();
    }

    private static String firstNonEmpty(String a, String b, String c) {
        if (a != null && a.length() > 0) return a;
        if (b != null && b.length() > 0) return b;
        return c == null ? "" : c;
    }

    private static String firstNonEmpty(String a, String b) {
        return firstNonEmpty(a, b, "");
    }
}
