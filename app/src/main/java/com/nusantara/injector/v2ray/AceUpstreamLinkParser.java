package com.nusantara.injector.v2ray;

import android.text.TextUtils;

import com.nusantara.mdevz.v2ray.V2RayLinkImporter;
import com.nusantara.mdevz.v2ray.V2RayProfile;
import com.v2ray.ang.dto.entities.ProfileItem;
import com.v2ray.ang.enums.EConfigType;
import com.v2ray.ang.fmt.ShadowsocksFmt;
import com.v2ray.ang.fmt.TrojanFmt;
import com.v2ray.ang.fmt.VlessFmt;
import com.v2ray.ang.fmt.VmessFmt;

/**
 * ACE adapter: parses share links with the COPIED v2rayNG parsers
 * (com.v2ray.ang.fmt.*) and maps the upstream {@link ProfileItem} onto our
 * editor model {@link V2RayProfile}. Used as the first-choice importer so
 * import behaves exactly like the runtime's own link handling; the editor's
 * legacy importer stays as the fallback.
 *
 * Never logs the link or any credential it contains.
 */
public final class AceUpstreamLinkParser {

    private AceUpstreamLinkParser() {
    }

    /**
     * @return a profile parsed by the upstream v2rayNG parsers, or null when
     *         upstream cannot handle the link (caller falls back).
     */
    public static V2RayProfile parse(String link) {
        if (link == null) return null;
        final String text = link.trim();
        try {
            ProfileItem item = null;
            if (text.startsWith("vmess://")) {
                item = VmessFmt.INSTANCE.parse(text);
            } else if (text.startsWith("vless://")) {
                item = VlessFmt.INSTANCE.parse(text);
            } else if (text.startsWith("trojan://")) {
                item = TrojanFmt.INSTANCE.parse(text);
            } else if (text.startsWith("ss://")) {
                item = ShadowsocksFmt.INSTANCE.parse(text);
            }
            if (item == null) return null;
            return map(item);
        } catch (Throwable t) {
            // Upstream parse failure -> legacy importer fallback.
            return null;
        }
    }

    private static V2RayProfile map(ProfileItem it) {
        V2RayProfile p = new V2RayProfile();
        p.name = nz(it.getRemarks());
        p.address = V2RayLinkImporter.bareHost(nz(it.getServer()));
        try {
            p.port = Integer.parseInt(nz(it.getServerPort()).trim());
        } catch (Exception e) {
            p.port = 0;
        }

        final String proto;
        if (it.getConfigType() == EConfigType.VMESS) proto = V2RayProfile.PROTOCOL_VMESS;
        else if (it.getConfigType() == EConfigType.VLESS) proto = V2RayProfile.PROTOCOL_VLESS;
        else if (it.getConfigType() == EConfigType.TROJAN) proto = V2RayProfile.PROTOCOL_TROJAN;
        else if (it.getConfigType() == EConfigType.SHADOWSOCKS) proto = V2RayProfile.PROTOCOL_SHADOWSOCKS;
        else return null; // wireguard/hysteria2/... are out of scope for our editor
        p.protocol = proto;

        p.secret = nz(it.getPassword());
        if (it.getMethod() != null && !it.getMethod().isEmpty()) {
            p.encryption = it.getMethod(); // vmess scy / ss method
        }
        p.flow = nz(it.getFlow());

        p.network = nz(it.getNetwork());
        if (p.network.isEmpty()) p.network = "tcp";
        // h2 transport was removed in Xray v26; splithttp was renamed xhttp
        if ("h2".equals(p.network) || "http".equals(p.network) || "splithttp".equals(p.network)) {
            p.network = "xhttp";
        }
        if ("xhttp".equals(p.network)) {
            p.xhttpMode = nz(it.getXhttpMode());
            p.xhttpExtra = nz(it.getXhttpExtra());
        }
        // ACE: providers embed advertising comments in vmess "path" values
        // ("/vmess#DONT-FORGOT-TO-SUPPORT-SSHMAX.COM..."). The legacy importer
        // always stripped everything after '#'; the upstream VmessFmt does not,
        // so do it here to keep the two import paths equivalent.
        p.wsPath = stripFragment(nz(it.getPath()));
        p.wsHost = nz(it.getHost());
        p.grpcService = stripFragment(nz(it.getServiceName()));
        p.grpcMode = nz(it.getMode()).isEmpty() ? "gun" : it.getMode();
        p.grpcAuthority = nz(it.getAuthority());
        p.kcpSeed = stripFragment(nz(it.getSeed()));
        if (nz(it.getHeaderType()).length() > 0 && "tcp".equals(p.network)) {
            p.tcpHeaderType = it.getHeaderType();
            p.tcpHosts = nz(it.getHost());
            p.tcpPath = stripFragment(nz(it.getPath()));
        }

        p.security = nz(it.getSecurity());
        if (p.security.isEmpty() && "reality".equals(nz(it.getSecurity()))) p.security = "reality";
        p.sni = nz(it.getSni());
        p.alpn = nz(it.getAlpn());
        p.fingerprint = nz(it.getFingerPrint());
        p.allowInsecure = it.getInsecure() != null && it.getInsecure();
        p.pbk = nz(it.getPublicKey());
        p.sid = nz(it.getShortId());
        p.spx = nz(it.getSpiderX());

        return p;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** ACE: drops the '#comment' part of a path/service value (see map()). */
    private static String stripFragment(String s) {
        if (s == null) return "";
        int hash = s.indexOf('#');
        return hash >= 0 ? s.substring(0, hash) : s;
    }
}
