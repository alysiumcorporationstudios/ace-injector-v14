package com.nusantara.mdevz.v2ray;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Clean interface for V2Ray rows delivered by a server list (e.g. a future
 * Supabase "servers" text column containing a V2Ray payload).
 *
 * The backend is NOT changed yet — when it is, each row's text payload can be:
 *   1. a share link (trojan://, vless://, vmess://, ss://), or
 *   2. a full Xray config JSON, or
 *   3. a JSON object { "name": "...", "config": { ... xray config ... } }.
 *
 * parse() converts any of those into a V2RayProfile ready for
 * V2RayProfileStore.save(); started via AceV2RayBridge (copied v2rayNG runtime).
 */
public final class V2RayServerRow {

    public String name = "";
    public String protocol = "";
    public String address = "";
    public int port = 0;
    /** Full Xray config JSON for this row. */
    public String configJson = "";
    public String raw = "";

    private V2RayServerRow() {}

    /** Parses one row payload; null when the payload is not V2Ray data. */
    public static V2RayServerRow parse(String payload) {
        if (payload == null || payload.trim().length() == 0) return null;
        String text = payload.trim();

        // 1. Share link
        String linkProto = V2RayLinkImporter.protocolOf(text);
        if (linkProto != null) {
            try {
                V2RayProfile p = V2RayLinkImporter.parse(text);
                return fromProfile(p);
            } catch (Exception ignored) {
                return null;
            }
        }

        // 2/3. JSON forms
        try {
            JSONObject root = new JSONObject(text);
            if (root.optJSONObject("config") != null) {
                // {"name": "...", "config": {...}}
                V2RayServerRow row = fromConfigObject(
                        root.optString("name", ""), root.getJSONObject("config").toString());
                return row;
            }
            // Plain xray config object
            return fromConfigObject("", text);
        } catch (Exception ignored) {
        }

        // Array of rows [{...}, {...}]
        try {
            JSONArray arr = new JSONArray(text);
            List<V2RayServerRow> rows = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                V2RayServerRow r = parse(o.optString("v2ray", o.optString("config_text", "")));
                if (r != null) rows.add(r);
            }
            if (!rows.isEmpty()) return rows.get(0);
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Parses a batch of row payloads, skipping unusable ones. */
    public static List<V2RayServerRow> parseAll(List<String> payloads) {
        List<V2RayServerRow> out = new ArrayList<>();
        if (payloads == null) return out;
        for (String p : payloads) {
            V2RayServerRow r = parse(p);
            if (r != null) out.add(r);
        }
        return out;
    }

    /** Converts a parsed row into a locally storable profile. */
    public V2RayProfile toProfile() {
        V2RayProfile p = new V2RayProfile();
        p.name = name;
        p.configJson = configJson;
        try {
            JSONObject root = new JSONObject(configJson);
            V2RayConfigBuilder.readForm(root, p);
        } catch (Exception ignored) {
        }
        return p;
    }

    private static V2RayServerRow fromProfile(V2RayProfile p) {
        V2RayServerRow r = new V2RayServerRow();
        r.name = p.name;
        r.protocol = p.protocol;
        r.address = p.address;
        r.port = p.port;
        r.configJson = p.configJson;
        r.raw = p.summary();
        return r;
    }

    private static V2RayServerRow fromConfigObject(String name, String configJson) {
        try {
            JSONObject root = new JSONObject(configJson);
            JSONObject ob = V2RayConfigBuilder.mainOutbound(root);
            if (ob == null) return null;
            V2RayServerRow r = new V2RayServerRow();
            r.configJson = configJson;
            r.protocol = ob.optString("protocol", "");
            if (name != null && name.length() > 0) {
                r.name = name;
            } else {
                r.name = r.protocol;
            }
            // Best-effort address/port for display
            V2RayProfile probe = new V2RayProfile();
            probe.protocol = r.protocol;
            V2RayConfigBuilder.readForm(root, probe);
            r.address = probe.address;
            r.port = probe.port;
            r.name = r.name + " — " + probe.badge();
            return r;
        } catch (Exception ignored) {
            return null;
        }
    }
}
